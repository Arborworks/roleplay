package dev.danielstephenson.arbor.roleplay;

/** Distances for chat radii and bird flights. Different dimensions are never near each other. */
final class Reach {
    private Reach() { }

    static double distance(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x1 - x2;
        double dy = y1 - y2;
        double dz = z1 - z2;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** True when both are in the same dimension and at most {@code radius} blocks apart. A NaN position is never near. */
    static boolean within(String dim1, double x1, double y1, double z1, String dim2, double x2, double y2, double z2, double radius) {
        if (dim1 == null || !dim1.equals(dim2)) {
            return false;
        }
        double d = distance(x1, y1, z1, x2, y2, z2);
        return !Double.isNaN(d) && d <= radius;
    }
}
