package network.vonix.trimmy.trim;

import java.util.Locale;

/**
 * Built-in Trimmy selection shapes. Like Chunky, shapes are aligned to chunk
 * boundaries: the centre is snapped to the centre of the chunk containing
 * (centerX, centerZ) and the radius is rounded up to whole chunks. A radius of 0
 * therefore selects the single chunk containing the centre point.
 */
public final class TrimShapes {
    private TrimShapes() {
    }

    public static TrimShape of(final String name, final double centerX, final double centerZ,
                               final double radiusX, final double radiusZ) {
        final int centerChunkX = (int) centerX >> 4;
        final int centerChunkZ = (int) centerZ >> 4;
        final int radiusChunksX = (int) Math.ceil(radiusX / 16.0D);
        final int radiusChunksZ = (int) Math.ceil(radiusZ / 16.0D);
        final double alignedCenterX = (double) (centerChunkX << 4) + 8.0D;
        final double alignedCenterZ = (double) (centerChunkZ << 4) + 8.0D;
        final double halfX = (double) (2 * radiusChunksX + 1) * 8.0D;
        final double halfZ = (double) (2 * radiusChunksZ + 1) * 8.0D;
        switch (name.toLowerCase(Locale.ROOT)) {
            case "square":
                return new Square(alignedCenterX, alignedCenterZ, halfX, halfZ);
            case "circle":
                return new Circle(alignedCenterX, alignedCenterZ, halfX, halfZ);
            default:
                throw new IllegalArgumentException("Unknown shape: " + name);
        }
    }

    public static final class Square implements TrimShape {
        private final double minX;
        private final double maxX;
        private final double minZ;
        private final double maxZ;

        public Square(final double centerX, final double centerZ, final double halfX, final double halfZ) {
            this.minX = centerX - halfX;
            this.maxX = centerX + halfX;
            this.minZ = centerZ - halfZ;
            this.maxZ = centerZ + halfZ;
        }

        @Override
        public boolean isBounding(final double x, final double z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        @Override
        public boolean mayIntersectBox(final double rMinX, final double rMinZ,
                                       final double rMaxX, final double rMaxZ) {
            return rMinX <= maxX && rMaxX >= minX && rMinZ <= maxZ && rMaxZ >= minZ;
        }

        @Override
        public boolean containsBox(final double rMinX, final double rMinZ,
                                   final double rMaxX, final double rMaxZ) {
            return rMinX >= minX && rMaxX <= maxX && rMinZ >= minZ && rMaxZ <= maxZ;
        }
    }

    public static final class Circle implements TrimShape {
        private final double centerX;
        private final double centerZ;
        private final double radiusX;
        private final double radiusZ;

        public Circle(final double centerX, final double centerZ, final double radiusX, final double radiusZ) {
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.radiusX = radiusX;
            this.radiusZ = radiusZ;
        }

        @Override
        public boolean isBounding(final double x, final double z) {
            if (radiusX <= 0 || radiusZ <= 0) {
                return x == centerX && z == centerZ;
            }
            final double dx = (x - centerX) / radiusX;
            final double dz = (z - centerZ) / radiusZ;
            return dx * dx + dz * dz <= 1.0D;
        }

        @Override
        public boolean mayIntersectBox(final double rMinX, final double rMinZ,
                                       final double rMaxX, final double rMaxZ) {
            // Conservative: overlap of the circle's bounding box with the region box.
            return rMinX <= centerX + radiusX && rMaxX >= centerX - radiusX
                    && rMinZ <= centerZ + radiusZ && rMaxZ >= centerZ - radiusZ;
        }
    }
}
