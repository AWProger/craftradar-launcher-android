package ru.craftradar.mobile;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.math.BigInteger;
import java.util.Arrays;

/** Evaluates one Fabric dependency alternative. Array alternatives are handled by the manifest reader. */
final class FabricRequirement {
    private static final Pattern VERSION = Pattern.compile(
            "(\\d+(?:\\.\\d+)*)(?:-([0-9A-Za-z.-]*))?(?:\\+[0-9A-Za-z.-]+)?");
    private static final Pattern TERM = Pattern.compile("(>=|<=|=|<|>|~|\\^)?(.+)");
    private static final Pattern WILDCARD = Pattern.compile("(\\d+(?:\\.\\d+)*)(?:\\.[xX*])+");

    private FabricRequirement() {}

    static boolean matches(String available, String alternative) {
        String expression = alternative.trim();
        if (expression.isEmpty() || expression.length() > 512 || expression.contains("||")) throw unsupported();
        boolean matches = true;
        for (String token : expression.split("\\s+")) {
            if (!matchesTerm(available, token)) matches = false;
        }
        return matches;
    }

    private static boolean matchesTerm(String available, String token) {
        if ("*".equals(token)) return true;
        Matcher term = TERM.matcher(token);
        if (!term.matches()) throw unsupported();
        String operator = term.group(1) == null ? "=" : term.group(1);
        String operand = term.group(2);
        if (operand.matches("^[=><~^].*")) throw unsupported();
        Version actual = Version.parse(available);
        Matcher wildcard = WILDCARD.matcher(operand);
        if (wildcard.matches()) {
            if (!operator.equals("=")) throw unsupported();
            return actual != null && actual.startsWith(Version.parse(wildcard.group(1)));
        }
        Version required = Version.parse(operand);
        if (actual == null || required == null) {
            if (operator.equals("=")) return available.equals(operand);
            throw unsupported();
        }
        int compare = actual.compareTo(required);
        return switch (operator) {
            case "=" -> compare == 0;
            case ">=" -> compare >= 0;
            case "<=" -> compare <= 0;
            case ">" -> compare > 0;
            case "<" -> compare < 0;
            case "^" -> compare >= 0 && actual.part(0).equals(required.part(0));
            case "~" -> compare >= 0 && actual.part(0).equals(required.part(0))
                    && actual.part(1).equals(required.part(1));
            default -> throw unsupported();
        };
    }

    private static IllegalArgumentException unsupported() {
        return new IllegalArgumentException("Unrecognised Fabric version predicate");
    }

    private record Version(BigInteger[] parts, String pre) implements Comparable<Version> {
        static Version parse(String value) {
            Matcher parsed = VERSION.matcher(value);
            if (!parsed.matches()) return null;
            String[] prerelease = parsed.group(2) == null ? null : parsed.group(2).split("\\.", -1);
            if (prerelease != null && !parsed.group(2).isEmpty()
                    && Arrays.stream(prerelease).anyMatch(String::isEmpty)) return null;
            return new Version(Arrays.stream(parsed.group(1).split("\\."))
                    .map(BigInteger::new).toArray(BigInteger[]::new), parsed.group(2));
        }

        BigInteger part(int position) { return position < parts.length ? parts[position] : BigInteger.ZERO; }

        boolean startsWith(Version range) {
            for (int i = 0; i < range.parts.length; i++) {
                if (!part(i).equals(range.part(i))) return false;
            }
            return true;
        }

        @Override public int compareTo(Version other) {
            for (int i = 0; i < Math.max(parts.length, other.parts.length); i++) {
                int order = part(i).compareTo(other.part(i));
                if (order != 0) return order;
            }
            if (pre == null || other.pre == null) return Boolean.compare(pre == null, other.pre == null);
            String[] left = pre.isEmpty() ? new String[0] : pre.split("\\.");
            String[] right = other.pre.isEmpty() ? new String[0] : other.pre.split("\\.");
            for (int i = 0; i < Math.min(left.length, right.length); i++) {
                int order = compareIdentifier(left[i], right[i]);
                if (order != 0) return order;
            }
            return Integer.compare(left.length, right.length);
        }

        private static int compareIdentifier(String left, String right) {
            boolean leftNumber = left.matches("\\d+");
            boolean rightNumber = right.matches("\\d+");
            if (leftNumber && rightNumber) return new BigInteger(left).compareTo(new BigInteger(right));
            if (leftNumber != rightNumber) return leftNumber ? -1 : 1;
            return left.compareTo(right);
        }
    }
}
