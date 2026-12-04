package ru.craftradar.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LightingColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;

/** Projects the two bundled Bedrock cube rigs and their original UV maps onto the workshop canvas. */
final class WorkshopPetModel {
    private static final String DIRECTORY = "workshop-pets/";
    private static WorkshopPetModel coalModel, fireflyModel;
    private static final int[][] SIDES = {{2,3,1,0}, {3,7,5,1}, {7,6,4,5}, {6,2,0,4}, {6,7,3,2}, {0,1,5,4}};
    private static final int[] SHADES = {245, 205, 200, 217, 255, 175};
    private static final int[] FORGE_LIGHT = {0x201c1a, 0x0d1016, 0x141820, 0x17202b, 0x2d3038, 0x080a0d};
    private static final float[] UNIT = {0,0, 1,0, 1,1};
    private static final RectF TILE = new RectF(0, 0, 1, 1);
    private static final double YAW = Math.toRadians(37), PITCH = Math.toRadians(19);
    private static final Comparator<Face> BY_DEPTH = (a,b) -> Float.compare(b.depth, a.depth);

    static WorkshopPetModel get(Context context, boolean firefly) {
        WorkshopPetModel existing = firefly ? fireflyModel : coalModel;
        if (existing != null) return existing;
        try {
            WorkshopPetModel model = new WorkshopPetModel(context, firefly);
            if (firefly) fireflyModel = model; else coalModel = model;
            return model;
        } catch (IOException | JSONException e) {
            throw new IllegalStateException("Invalid bundled workshop pet", e);
        }
    }

    private static final class Bone {
        final String name;
        final Bone parent;
        final float[] pivot, rest;
        final float[] transform = new float[16];
        Bone(JSONObject data, HashMap<String,Bone> bones) throws JSONException {
            name = data.getString("name");
            parent = bones.get(data.optString("parent"));
            pivot = vector(data.getJSONArray("pivot"));
            rest = vector(data.optJSONArray("rotation"));
        }
    }

    private static final class Face {
        final Bone bone;
        final Rect uv;
        final ColorFilter light;
        final float[] vertices = new float[12], screen = new float[8];
        float depth;
        Face(Bone bone, Rect uv, int side, float[] origin, float[] size, boolean mirror) {
            this.bone = bone;
            this.uv = uv;
            int shade = SHADES[side];
            light = new LightingColorFilter(0xff000000 | shade * 0x010101, FORGE_LIGHT[side]);
            for (int i = 0; i < 4; i++) {
                int corner = SIDES[side][mirror ? (1-i+4)%4 : i];
                for (int axis = 0; axis < 3; axis++)
                    vertices[3*i+axis] = origin[axis] + (((corner >> axis) & 1) * size[axis]);
            }
        }
    }

    private final Bitmap texture;
    private final ArrayList<Bone> bones = new ArrayList<>();
    private final ArrayList<Face> faces = new ArrayList<>(), visible = new ArrayList<>();
    private final RectF restBounds = new RectF();
    private final Matrix mapping = new Matrix();
    private final Paint pixel = new Paint();
    private final boolean firefly;

    private WorkshopPetModel(Context context, boolean firefly) throws IOException, JSONException {
        this.firefly = firefly;
        String base = DIRECTORY + (firefly ? "firefly" : "coal");
        JSONObject data;
        try (InputStream input = context.getAssets().open(base + ".geo.json");
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[4096];
            for (int n; (n = input.read(chunk)) != -1;) bytes.write(chunk, 0, n);
            data = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
        }
        try (InputStream image = context.getAssets().open(base + ".png")) {
            texture = BitmapFactory.decodeStream(image);
        }
        if (texture == null) throw new IOException("Missing pet texture");
        JSONObject geometry = firefly ? data.getJSONObject("geometry.boomfly")
                : data.getJSONArray("minecraft:geometry").getJSONObject(0);
        JSONArray definitions = geometry.getJSONArray("bones");
        HashMap<String,Bone> named = new HashMap<>();
        for (int i = 0; i < definitions.length(); i++) {
            JSONObject definition = definitions.getJSONObject(i);
            Bone bone = new Bone(definition, named);
            named.put(bone.name, bone);
            bones.add(bone);
            JSONArray cubes = definition.getJSONArray("cubes");
            for (int j = 0; j < cubes.length(); j++) {
                JSONObject cube = cubes.getJSONObject(j);
                float[] size = vector(cube.getJSONArray("size"));
                float[] origin = vector(cube.getJSONArray("origin"));
                JSONArray uv = cube.getJSONArray("uv");
                int u = uv.getInt(0), v = uv.getInt(1);
                int w = Math.round(size[0]), h = Math.round(size[1]), d = Math.round(size[2]);
                Rect[] tiles = {rect(u+d,v+d,w,h), rect(u+d+w,v+d,d,h), rect(u+2*d+w,v+d,w,h),
                        rect(u,v+d,d,h), rect(u+d,v,w,d), rect(u+d+w,v,w,d)};
                boolean mirror = cube.optBoolean("mirror", definition.optBoolean("mirror"));
                for (int side = 0; side < 6; side++) {
                    int tile = mirror && side == 1 ? 3 : mirror && side == 3 ? 1 : side;
                    faces.add(new Face(bone, tiles[tile], side, origin, size, mirror));
                }
            }
        }
        project(0, 0, 0);
        restBounds.set(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY);
        for (Face face : faces) for (int v = 0; v < 8; v += 2) {
            restBounds.left = Math.min(restBounds.left, face.screen[v]);
            restBounds.right = Math.max(restBounds.right, face.screen[v]);
            restBounds.top = Math.min(restBounds.top, face.screen[v+1]);
            restBounds.bottom = Math.max(restBounds.bottom, face.screen[v+1]);
        }
        pixel.setFilterBitmap(false);
    }

    private static Rect rect(int x, int y, int width, int height) { return new Rect(x,y,x+width,y+height); }
    private static float[] vector(JSONArray values) throws JSONException {
        if (values == null) return new float[3];
        return new float[]{(float) values.getDouble(0), (float) values.getDouble(1), (float) values.getDouble(2)};
    }

    void draw(Canvas canvas, int width, int height, float seconds, int pose, float reaction) {
        project(seconds, pose, reaction);
        float scale = Math.min(width * .86f / restBounds.width(), height * .74f / restBounds.height());
        float bob = firefly ? (float) Math.sin(seconds*2) * height*.04f : 0f;
        float jump = pose == 0 ? reaction * height * .16f : 0;
        canvas.save();
        canvas.translate(width*.5f, height*(firefly ? .49f : .91f) - bob - jump);
        canvas.scale(scale, scale);
        canvas.translate(-restBounds.centerX(), firefly ? -restBounds.centerY() : -restBounds.bottom);
        visible.sort(BY_DEPTH);
        for (Face face : visible) {
            if (!mapping.setPolyToPoly(UNIT,0,face.screen,0,3)) continue;
            canvas.save();
            canvas.concat(mapping);
            pixel.setColorFilter(face.light);
            canvas.drawBitmap(texture, face.uv, TILE, pixel);
            canvas.restore();
        }
        canvas.restore();
    }

    private void project(float seconds, int pose, float reaction) {
        for (Bone bone : bones) {
            float rx = bone.rest[0], ry = bone.rest[1], rz = bone.rest[2];
            // Boomfly's published move clip rotates paired wing/tip bones and tail segments.
            if (firefly) {
                float flap = 16f * (float)Math.cos(Math.toRadians(148.9690267) * seconds);
                if (bone.name.startsWith("wing")) rz += bone.name.endsWith("0") ? flap : -flap;
                if (bone.name.startsWith("tail")) rx += -5f * (float)Math.cos(Math.toRadians(297.9380535) * seconds)-5f;
                if (bone.name.equals("body")) ry += reaction*24;
            } else {
                switch (bone.name) {
                    case "head" -> { ry += 7f*(float)Math.sin(seconds*1.35); rx += (pose==1 ? 33 : -6)*reaction; }
                    case "tail" -> { rx += 56; rz += 16f*(float)Math.sin(seconds*3.4); }
                    case "leg0", "leg3" -> rx += (pose==2 ? -28 : 15)*reaction;
                    case "leg1", "leg2" -> rx += (pose==2 ? 28 : -15)*reaction;
                    case "upperBody" -> rx += (pose==2 ? -10 : 4)*reaction;
                    default -> {}
                }
            }
            float[] m = bone.transform, p = bone.pivot;
            if (bone.parent == null) android.opengl.Matrix.setIdentityM(m,0);
            else System.arraycopy(bone.parent.transform,0,m,0,16);
            android.opengl.Matrix.translateM(m,0,p[0],p[1],p[2]);
            if (rz != 0) android.opengl.Matrix.rotateM(m,0,rz,0,0,1);
            if (ry != 0) android.opengl.Matrix.rotateM(m,0,-ry,0,1,0);
            if (rx != 0) android.opengl.Matrix.rotateM(m,0,-rx,1,0,0);
            android.opengl.Matrix.translateM(m,0,-p[0],-p[1],-p[2]);
        }
        visible.clear();
        for (Face face : faces) {
            float[] m = face.bone.transform;
            face.depth = 0;
            for (int i = 0; i < 4; i++) {
                float x = face.vertices[3*i], y = face.vertices[3*i+1], z = face.vertices[3*i+2];
                float wx = m[0]*x + m[4]*y + m[8]*z + m[12];
                float wy = m[1]*x + m[5]*y + m[9]*z + m[13];
                float wz = m[2]*x + m[6]*y + m[10]*z + m[14];
                double away = wz*Math.cos(YAW) - wx*Math.sin(YAW);
                face.screen[2*i] = (float)(wx*Math.cos(YAW) + wz*Math.sin(YAW));
                face.screen[2*i+1] = (float)(-wy*Math.cos(PITCH) - away*Math.sin(PITCH));
                face.depth += (float)(away*Math.cos(PITCH) - wy*Math.sin(PITCH));
            }
            // Render both sides of mirrored and transparent wing faces using the same painter order.
            visible.add(face);
        }
    }
}
