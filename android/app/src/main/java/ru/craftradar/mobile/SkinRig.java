package ru.craftradar.mobile;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LightingColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import java.util.Objects;

/** Six pivoted Minecraft cuboids in skin-pixel units. +Y points down and +Z towards the player. */
final class SkinRig {
    enum Action { IDLE, WAVE, WALK, JUMP, HIT, LOOK }
    enum Strike { LEAD, OTHER, BOTH }
    Strike strike = Strike.LEAD;
    boolean twoHanded;

    record ToolTip(float x, float y) {}

    interface MiningEquipment extends LobbyHeader.Avatar.Equipment {
        boolean isWorkshop();
        boolean holdsPick();
        int pickMaterial();
        default ToolTip offHandTip() { return null; }
    }
    // Coordinates are sprite pixels. The grip is on the handle, the point is the lower outside tooth.
    private static final String[] WORK_PICK = {
            ".xxxxx......", ".h++++xx....", "..xxxxmmxx..", ".....xhm+mx.", "......x/mmmX",
            ".....x//xxmX", "....x//x..xX", "...x//x.....", "..x//x......", ".x//x.......",
            "x//x........", ".xx........."};
    private static final float GRIP_X=2.5f, GRIP_Y=9.5f, TOOTH_X=11.5f, TOOTH_Y=6.5f;
    private static final float IMPACT_ANGLE = 64;
    private static final float OFF_HAND_IMPACT_ANGLE = -105;
    private static final float CONTACT = .50f;
    private static final float CHIPS_END = .94f;
    private static final float CAMERA_DISTANCE = 86;
    private static final float[] UNIT = {0,0, 1,0, 1,1, 0,1};
    private static final RectF TILE = new RectF(0, 0, 1, 1);
    // Faces in atlas order, clockwise as viewed from outside. First corner = upper left texel.
    private static final int[][] FACES = {{0,1,2,3}, {1,5,6,2}, {5,4,7,6}, {4,0,3,7}, {4,5,1,0}, {3,2,6,7}};
    private static final ColorFilter[] LIGHT = new ColorFilter[24];
    static {
        for (int i = 0; i < LIGHT.length; i++) {
            int level = 156 + i * 4;
            LIGHT[i] = new LightingColorFilter(0xff000000 | level << 16 | level << 8 | level, 0);
        }
    }

    private static final class Node {
        // Rotation in parent space (Rz Ry Rx), followed by translation at the anatomical pivot.
        final double[] rot = new double[9], local = new double[9];
        double x,y,z;
        void set(Node parent, double dx, double dy, double dz, double pitch, double yaw, double roll) {
            double a = Math.toRadians(pitch), b = Math.toRadians(yaw), c = Math.toRadians(roll);
            double sx=Math.sin(a), cx=Math.cos(a), sy=Math.sin(b), cy=Math.cos(b), sz=Math.sin(c), cz=Math.cos(c);
            local[0]=cz*cy; local[1]=cz*sy*sx-sz*cx; local[2]=cz*sy*cx+sz*sx;
            local[3]=sz*cy; local[4]=sz*sy*sx+cz*cx; local[5]=sz*sy*cx-cz*sx;
            local[6]=-sy; local[7]=cy*sx; local[8]=cy*cx;
            if (parent == null) {
                System.arraycopy(local,0,rot,0,9);
                x=dx; y=dy; z=dz;
                return;
            }
            for (int r=0; r<9; r+=3) {
                for (int j=0; j<3; j++) rot[r+j] = parent.rot[r]*local[j] + parent.rot[r+1]*local[3+j] + parent.rot[r+2]*local[6+j];
            }
            x=parent.x+parent.axis(0,dx,dy,dz); y=parent.y+parent.axis(3,dx,dy,dz); z=parent.z+parent.axis(6,dx,dy,dz);
        }
        double axis(int row, double px, double py, double pz) {
            return rot[row]*px + rot[row+1]*py + rot[row+2]*pz;
        }
    }

    private static final class Face {
        final float[] screen = new float[8];
        final Rect uv = new Rect();
        int gear, light;
        float depth;
    }
    private final Node camera = new Node(), yaw = new Node(), hips = new Node(), chest = new Node(), head = new Node(),
            nearArm = new Node(), farArm = new Node(), nearLeg = new Node(), farLeg = new Node();
    private final Face[] faces = new Face[80], order = new Face[80];
    private final double[] vx = new double[8], vy = new double[8], vz = new double[8];
    private final float[] screenX = new float[8], screenY = new float[8];
    private final Matrix mapping = new Matrix();
    private final Paint pixel = new Paint();
    private final Paint solid = new Paint();
    private final float[] panel = new float[8];
    private final Matrix panelMap = new Matrix();
    private int count;
    private float scale, centerX, centerY;
    private float gripX, gripY, handAngle, oreX, oreY;
    private float farGripX, farGripY, offHandAngle, offOreX, offOreY;
    private int oreWidth, oreHeight;
    private float oreShoulder, oreFacing;
    private boolean oreTwoHanded;
    private ToolTip oreTip;
    private double altitude;

    SkinRig() {
        for (int i=0; i<faces.length; i++) faces[i] = new Face();
        pixel.setFilterBitmap(false);
    }

    private static double mix(double a, double b, double t) {
        double smooth = t*t*(3-2*t);
        return a + (b-a)*smooth;
    }
    private static double arc(double t) { return Math.sin(Math.PI * t); }

    private void pose(Action action, double t, double clock, float shoulder, boolean mining, Strike style) {
        double breathe = Math.sin(clock*1.7), scan = Math.sin(clock*.84);
        double step=0, crouch=0, hit=0, wind=0, wave=0, look=0, air=0;
        altitude=0;
        switch (action) {
            case WALK: step=fittingStrength*Math.sin(t*Math.PI*4)*Math.min(1,arc(t)*3); break;
            case WAVE: wave=fittingStrength*Math.min(1,arc(t)*2); break;
            case LOOK: look=arc(t); break;
            case HIT:
                double windEnd = .21, reboundEnd = .64;
                double drop = (t-windEnd)/(CONTACT-windEnd);
                wind = t<windEnd ? mix(0,1,t/windEnd) : t<CONTACT ? mix(1,0,drop) : 0;
                hit = t<windEnd ? 0 : t<CONTACT ? mix(0,1,drop)
                        : t<reboundEnd ? mix(1,.70,(t-CONTACT)/(reboundEnd-CONTACT))
                        : mix(.70,0,(t-reboundEnd)/(1-reboundEnd));
                break;
            case JUMP:
                if (t<.19) crouch=mix(0,1,t/.19);
                else if (t<.30) crouch=mix(1,0,(t-.19)/.11);
                else if (t<.77) { double f=(t-.30)/.47; air=4*f*(1-f); altitude=5.1*air; }
                else if (t<.85) crouch=mix(0,.70,(t-.77)/.08);
                else crouch=mix(.70,0,(t-.85)/.15);
                break;
            default: break;
        }
        if (mining && hit>0) {
            breathe *= 1-hit;
            scan *= 1-hit;
        }
        double nearThigh=31*step-24*crouch-23*air+9*wind-5*hit;
        double farThigh=-31*step+24*crouch+17*air-6*wind+10*hit;
        double nearRoll=-1.5-17*crouch, farRoll=1.5+17*crouch;
        camera.set(null,0,0,0,-12,0,0);
        yaw.set(camera,0,0,0,0,-20 + facingOffset,0);
        // Plant the lowest sole on the floor, then lift the whole rig during the airborne phase.
        double support=Math.max(sole(nearThigh,nearRoll),sole(farThigh,farRoll));
        hips.set(yaw,.38*step+.32*wind-.38*hit,16-support-altitude,0,0,-4*step,0);
        nearLeg.set(hips,2,0,0,nearThigh,0,nearRoll);
        farLeg.set(hips,-2,0,0,farThigh,0,farRoll);
        chest.set(hips,0,0,0,-2-.9*breathe-10*crouch-8*hit,4*step+13*wind-11*hit,1.1*breathe-4*wind+4*hit);
        head.set(chest,0,-12,0,1.2*breathe+6*hit+4*wave,-2+6*scan+22*look-3*step,1.7*breathe-7*wave);
        double pitch=4-30*step+8*air-22*wind+79*hit-12*crouch+18*wave;
        double roll=-4-1.6*breathe-146*wave-14*wave*Math.sin(t*7*Math.PI)-9*air;
        if (mining) {
            // Swing outside the silhouette. Backswing lifts the whole rigid arm, then the shoulder drives it down.
            pitch += 9 + 38*wind - 60*hit;
            roll -= 13 + 100*wind + 10*hit;
        }
        boolean usesOther = mining && action == Action.HIT && style != Strike.LEAD;
        if (usesOther && style == Strike.OTHER) {
            pitch = 13 - 9*wind + 10*hit;
            roll = -17 - 1.6*breathe - 7*wind - 3*hit;
        }
        nearArm.set(chest,shoulder,-10,0,pitch,-4*hit,roll);
        // Keep the far-hand swing to its side of the body during the descent.
        double offPitch = usesOther ? -3+24*wind+22*hit : -3+30*step-8*air+11*wind-17*hit+7*crouch;
        double offRoll = 4 + 1.5*breathe + (usesOther ? 96*wind+33*hit : 11*air);
        farArm.set(chest,-shoulder,-10,0,offPitch,usesOther ? 4*hit : 0,offRoll);
        handAngle=(float)(usesOther && style == Strike.OTHER
                ? -12-8*wind+10*hit : -12-52*wind+(IMPACT_ANGLE+12)*hit);
        offHandAngle = usesOther ? (float)(12+36*wind+(OFF_HAND_IMPACT_ANGLE-12)*hit) : 12f;
    }

    private static double sole(double pitch, double roll) {
        double p=Math.toRadians(pitch), r=Math.toRadians(roll);
        return 12*Math.cos(p)*Math.cos(r)+2*Math.abs(Math.sin(p)*Math.cos(r))+2*Math.abs(Math.sin(r));
    }

    float facingOffset;
    float fittingStrength = 1f;

    void draw(Canvas canvas, int width, int height, Bitmap skin, boolean slim,
              Action action, float t, double clock, LobbyHeader.Avatar.Equipment equipment) {
        if (width<1 || height<1 || skin==null) return;
        MiningEquipment mine = equipment instanceof MiningEquipment && ((MiningEquipment)equipment).isWorkshop()
                ? (MiningEquipment)equipment : null;
        boolean dualScene = mine!=null && twoHanded;
        float frameWidth = mine==null ? 30f : dualScene ? 46f : 38f;
        scale=Math.min(width/frameWidth,height/(dualScene?46f:42f));
        centerX=width*.50f - (mine!=null && !dualScene ? scale*5 : 0);
        centerY=height*.55f;
        int arm = slim ? 3 : 4;
        float shoulder = 4+arm*.5f;
        Strike activeStrike = twoHanded ? strike : Strike.LEAD;
        if (mine!=null) updateOre(width,height,shoulder,mine.offHandTip());
        pose(action,t,clock,shoulder,mine!=null,activeStrike);
        if (mine!=null) {
            projectGrip();
            projectOffHandGrip();
        }
        count=0;
        boolean modern=skin.getHeight()>=64;
        cuboid(chest,0,-6,0,8,12,4,16,16,0,false);
        cuboid(head,0,-4,0,8,8,8,0,0,0,false);
        cuboid(head,0,-4,0,8,8,8,32,0,.50,false);
        cuboid(nearArm,0,4,0,arm,12,4,modern?32:40,modern?48:16,0,!modern);
        cuboid(farArm,0,4,0,arm,12,4,40,16,0,false);
        cuboid(nearLeg,0,6,0,4,12,4,modern?16:0,modern?48:16,0,!modern);
        cuboid(farLeg,0,6,0,4,12,4,0,16,0,false);
        if (modern) {
            cuboid(chest,0,-6,0,8,12,4,16,32,.25,false);
            cuboid(nearArm,0,4,0,arm,12,4,48,48,.25,false);
            cuboid(farArm,0,4,0,arm,12,4,40,32,.25,false);
            cuboid(nearLeg,0,6,0,4,12,4,0,48,.25,false);
            cuboid(farLeg,0,6,0,4,12,4,0,32,.25,false);
        }
        if (equipment!=null) {
            attachment(chest,0,-6,2.4,1);
            attachment(head,0,-4,4.6,2);
            if (mine==null) attachment(nearArm,0,8.5,2.45,3);
        }
        pixel.setColorFilter(null);
        pixel.setColor(0x5010151d);
        project(0, yaw.y+yaw.axis(3,0,16.3,0), yaw.z+yaw.axis(6,0,16.3,0),0);
        float floorY = screenY[0];
        float rx=scale*(float)(8-altitude*.42), ry=scale*1.5f;
        canvas.drawOval(centerX-rx,floorY-ry,centerX+rx,floorY+ry,pixel);
        if (mine!=null) {
            drawOre(canvas,oreX,oreY,0);
            if (dualScene) {
                float support = Math.max(0,(floorY-offOreY)/scale-6.45f);
                drawOre(canvas,offOreX,offOreY,support);
            }
        }
        pixel.setColor(0xffffffff);
        // Stable painter ordering also interleaves outer clothing, equipment and the skin.
        for (int i=0; i<count; i++) {
            Face f=faces[i];
            int j=i;
            while (j>0 && order[j-1].depth>f.depth) { order[j]=order[j-1]; j--; }
            order[j]=f;
        }
        for (int i=0; i<count; i++) {
            Face f=order[i];
            if (!mapping.setPolyToPoly(UNIT,0,f.screen,0,4)) continue;
            canvas.save();
            canvas.concat(mapping);
            if (f.gear==0) {
                pixel.setColorFilter(LIGHT[f.light]);
                canvas.drawBitmap(skin,f.uv,TILE,pixel);
            } else if (f.gear==1) equipment.drawChest(canvas);
            else if (f.gear==2) equipment.drawHead(canvas);
            else equipment.drawHeld(canvas);
            canvas.restore();
        }
        if (mine!=null) {
            drawPick(canvas,mine.pickMaterial());
            if (!mine.holdsPick()) drawOffHandTool(canvas,mine);
            if (action==Action.HIT && t>=CONTACT && t<CHIPS_END) {
                float progress = (t-CONTACT)/(CHIPS_END-CONTACT);
                if (activeStrike!=Strike.OTHER) drawChips(canvas,oreX,oreY,progress);
                if (activeStrike!=Strike.LEAD) drawChips(canvas,offOreX,offOreY,progress);
            }
        }
    }

    private void updateOre(int width, int height, float shoulder, ToolTip tip) {
        if (oreWidth==width && oreHeight==height && oreShoulder==shoulder && oreFacing==facingOffset
                && oreTwoHanded==twoHanded && Objects.equals(oreTip,tip)) return;
        oreWidth=width; oreHeight=height; oreShoulder=shoulder; oreFacing=facingOffset;
        oreTwoHanded=twoHanded; oreTip=tip;
        calibrateOre(shoulder,tip);
    }

    private void calibrateOre(float shoulder, ToolTip offTip) {
        // The blocks stay put. Use the same contact pose, grip and rotation as the visible tools.
        pose(Action.HIT,CONTACT,0,shoulder,true,Strike.BOTH);
        projectGrip();
        double a = Math.toRadians(handAngle);
        float x = TOOTH_X-GRIP_X, y = TOOTH_Y-GRIP_Y;
        oreX = gripX+(float)(Math.cos(a)*x-Math.sin(a)*y)*scale;
        oreY = gripY+(float)(Math.sin(a)*x+Math.cos(a)*y)*scale;
        if (!twoHanded) return;
        if (offTip == null) {
            vertex(farArm,0,0,10.8,2.45);
            offOreX=screenX[0]; offOreY=screenY[0];
            return;
        }
        projectOffHandGrip();
        a = Math.toRadians(offHandAngle);
        x = -offTip.x(); y = offTip.y();
        offOreX = farGripX+(float)(Math.cos(a)*x-Math.sin(a)*y)*scale;
        offOreY = farGripY+(float)(Math.sin(a)*x+Math.cos(a)*y)*scale;
    }

    private void projectGrip() {
        vertex(nearArm,0,1.1,8.5,2.4);
        gripX=screenX[0]; gripY=screenY[0];
    }

    private void projectOffHandGrip() {
        vertex(farArm,0,0,8.5,2.45);
        farGripX=screenX[0]; farGripY=screenY[0];
    }

    private void drawOffHandTool(Canvas canvas, MiningEquipment equipment) {
        canvas.save();
        canvas.translate(farGripX,farGripY);
        canvas.scale(scale,scale);
        canvas.rotate(offHandAngle);
        canvas.scale(-1,1);
        equipment.drawHeld(canvas);
        canvas.restore();
    }

    private void drawPick(Canvas c,int material) {
        // A thin item turned exactly edge-on disappears. Face its broad side towards the scene camera,
        // rotate around the projected palm, and draw the grip in front of the fingers.
        c.save(); c.translate(gripX,gripY); c.scale(scale,scale); c.rotate(handAngle); c.translate(-GRIP_X,-GRIP_Y);
        for (int y=0;y<WORK_PICK.length;y++) for (int x=0;x<WORK_PICK[y].length();x++) {
            int color;
            switch (WORK_PICK[y].charAt(x)) {
                case 'x': color=0xff362d27; break;
                case 'X': color=0xffdbc99a; break;
                case 'm': color=material; break;
                case 'h': color=0xffba9669; break;
                case '+': color=0xfff0dec0; break;
                case '/': color=0xffa77548; break;
                default: continue;
            }
            solid.setColor(color);
            c.drawRect(x,y,x+1,y+1,solid);
        }
        c.restore();
    }

    private void drawOre(Canvas c,float x,float y,float support) {
        c.save(); c.translate(x,y); c.scale(scale,scale);
        solid.setColor(0x55212a2d); c.drawOval(-5f,4.4f+support,5.2f,7.6f+support,solid);
        if (support > 0) {
            float spread = Math.min(.9f,support*.14f);
            oreFace(c,-4.1f,4.8f,0,6.45f,0,6.45f+support,-4.1f-spread,4.8f+support,0xff364650,0);
            oreFace(c,0,6.45f,4.1f,4.8f,4.1f+spread,4.8f+support,0,6.45f+support,0xff2b3b44,0);
        }
        oreFace(c,-4.1f,0, 0,1.65f, 0,6.45f,-4.1f,4.8f,0xff5d6971,0xffd29753);
        oreFace(c,0,1.65f,4.1f,0,4.1f,4.8f,0,6.45f,0xff445862,0xffc78147);
        oreFace(c,0,-1.65f,4.1f,0,0,1.65f,-4.1f,0,0xff87949a,0xffffce7d);
        c.restore();
    }

    private void oreFace(Canvas c,float x0,float y0,float x1,float y1,float x2,float y2,
                         float x3,float y3,int stone,int mineral) {
        panel[0]=x0; panel[1]=y0; panel[2]=x1; panel[3]=y1;
        panel[4]=x2; panel[5]=y2; panel[6]=x3; panel[7]=y3;
        if (!panelMap.setPolyToPoly(UNIT,0,panel,0,4)) return;
        c.save(); c.concat(panelMap);
        solid.setColor(stone); c.drawRect(0,0,1,1,solid);
        if (mineral != 0) {
            solid.setColor(0x5c30383c); c.drawRect(.06f,.55f,.3f,.68f,solid); c.drawRect(.62f,.12f,.84f,.23f,solid);
            solid.setColor(mineral); c.drawRect(.18f,.19f,.41f,.34f,solid); c.drawRect(.31f,.32f,.48f,.47f,solid);
            c.drawRect(.61f,.62f,.83f,.79f,solid);
        }
        c.restore();
    }

    private void drawChips(Canvas c,float originX,float originY,float elapsed) {
        c.save(); c.translate(originX,originY); c.scale(scale,scale);
        for (int i=0;i<6;i++) {
            float x=(i-2.5f)*3.1f*elapsed, y=-(6+i%3*3)*elapsed+(8+i%2)*elapsed*elapsed;
            float size=(i%2==0?.9f:.65f)*(1-.65f*elapsed);
            solid.setColor(i%2==0?0xffedba71:0xffcad4d7);
            solid.setAlpha(Math.round(255*(1-elapsed)));
            c.drawRect(x-size,y-size,x+size,y+size,solid);
        }
        c.restore();
    }

    private void project(double x, double y, double z, int i) {
        double perspective=CAMERA_DISTANCE/(CAMERA_DISTANCE-z);
        screenX[i]=(float)(centerX+scale*x*perspective);
        screenY[i]=(float)(centerY+scale*y*perspective);
    }
    private void vertex(Node node, int i, double x, double y, double z) {
        vx[i]=node.x+node.axis(0,x,y,z); vy[i]=node.y+node.axis(3,x,y,z); vz[i]=node.z+node.axis(6,x,y,z);
        project(vx[i],vy[i],vz[i],i);
    }
    private void attachment(Node n,double x,double y,double z,int kind) {
        vertex(n,0,x,y,z); vertex(n,1,x+1,y,z); vertex(n,2,x+1,y+1,z); vertex(n,3,x,y+1,z);
        Face face=face(FACES[0],false,false);
        if (face!=null) face.gear=kind;
    }
    private void cuboid(Node node,double x,double y,double z,int w,int h,int d,int u,int v,double inflate,boolean mirror) {
        double a=w*.5+inflate,b=h*.5+inflate,c=d*.5+inflate;
        for (int i=0;i<8;i++) {
            int corner=i%4;
            vertex(node,i,x+(corner==1||corner==2?a:-a),y+(corner>=2?b:-b),z+(i<4?c:-c));
        }
        for (int side=0;side<6;side++) {
            Face f=face(FACES[side],mirror,true);
            if (f==null) continue;
            int region=mirror&&side==1?3:mirror&&side==3?1:side;
            int left=u+d,top=v+d,sw=w,sh=h;
            switch (region) {
                case 1: left=u+d+w; sw=d; break;
                case 2: left=u+2*d+w; break;
                case 3: left=u; sw=d; break;
                case 4: top=v; sh=d; break;
                case 5: left=u+d+w; top=v; sh=d; break;
                default: break;
            }
            f.uv.set(left,top,left+sw,top+sh);
        }
    }
    private Face face(int[] ids, boolean mirror, boolean cull) {
        int a=ids[0],b=ids[1],d=ids[3];
        float cross=(screenX[b]-screenX[a])*(screenY[d]-screenY[a])-(screenY[b]-screenY[a])*(screenX[d]-screenX[a]);
        if (cull && cross<=.001f) return null;
        Face f=faces[count++];
        f.gear=0; f.depth=0;
        for (int j=0;j<4;j++) {
            int i=ids[mirror?(j^1):j];
            f.screen[2*j]=screenX[i]; f.screen[2*j+1]=screenY[i]; f.depth+=vz[i]*.25;
        }
        double ax=vx[b]-vx[a], ay=vy[b]-vy[a], az=vz[b]-vz[a];
        double bx=vx[d]-vx[a], by=vy[d]-vy[a], bz=vz[d]-vz[a];
        double nx=ay*bz-az*by, ny=az*bx-ax*bz, nz=ax*by-ay*bx;
        double n=Math.sqrt(nx*nx+ny*ny+nz*nz);
        double light=n==0?0:(-.30*nx-.58*ny+.72*nz)/n;
        f.light=(int)Math.round(23*Math.max(0,Math.min(1,light)));
        return f;
    }
}
