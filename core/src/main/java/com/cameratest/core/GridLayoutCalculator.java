package com.cameratest.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Deterministic 1-6 channel grid and aspect-preserving fit-center geometry. */
public final class GridLayoutCalculator {
    public enum Orientation {
        PORTRAIT,
        LANDSCAPE
    }

    private GridLayoutCalculator() {
    }

    public static GridLayout calculate(int channelCount, int availableWidthPx,
                                       int availableHeightPx) {
        if (channelCount < 1 || channelCount > 6) {
            throw new IllegalArgumentException("channelCount must be in 1..6");
        }
        requirePositive(availableWidthPx, "availableWidthPx");
        requirePositive(availableHeightPx, "availableHeightPx");
        Orientation orientation = availableWidthPx >= availableHeightPx
                ? Orientation.LANDSCAPE : Orientation.PORTRAIT;
        int columns;
        if (orientation == Orientation.PORTRAIT) {
            columns = channelCount <= 2 ? 1 : 2;
        } else {
            columns = channelCount == 1 ? 1 : channelCount <= 4 ? 2 : 3;
        }
        int rows = (channelCount + columns - 1) / columns;
        List<Cell> cells = new ArrayList<Cell>(channelCount);
        int columnBase = availableWidthPx / columns;
        int columnRemainder = availableWidthPx % columns;
        int rowBase = availableHeightPx / rows;
        int rowRemainder = availableHeightPx % rows;
        for (int index = 0; index < channelCount; index++) {
            int row = index / columns;
            int column = index % columns;
            int x = column * columnBase + Math.min(column, columnRemainder);
            int y = row * rowBase + Math.min(row, rowRemainder);
            int width = columnBase + (column < columnRemainder ? 1 : 0);
            int height = rowBase + (row < rowRemainder ? 1 : 0);
            cells.add(new Cell(index + 1, x, y, width, height));
        }
        return new GridLayout(channelCount, columns, rows, orientation, cells);
    }

    public static FitRect fitCenter(int cellWidthPx, int cellHeightPx,
                                    int sourceWidthPx, int sourceHeightPx) {
        requirePositive(cellWidthPx, "cellWidthPx");
        requirePositive(cellHeightPx, "cellHeightPx");
        requirePositive(sourceWidthPx, "sourceWidthPx");
        requirePositive(sourceHeightPx, "sourceHeightPx");
        double scale = Math.min((double) cellWidthPx / sourceWidthPx,
                (double) cellHeightPx / sourceHeightPx);
        int width = Math.max(1, (int) Math.round(sourceWidthPx * scale));
        int height = Math.max(1, (int) Math.round(sourceHeightPx * scale));
        width = Math.min(width, cellWidthPx);
        height = Math.min(height, cellHeightPx);
        return new FitRect((cellWidthPx - width) / 2, (cellHeightPx - height) / 2,
                width, height);
    }

    private static void requirePositive(int value, String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }

    public static final class GridLayout {
        private final int channelCount;
        private final int columns;
        private final int rows;
        private final Orientation orientation;
        private final List<Cell> cells;

        private GridLayout(int channelCount, int columns, int rows,
                           Orientation orientation, List<Cell> cells) {
            this.channelCount = channelCount;
            this.columns = columns;
            this.rows = rows;
            this.orientation = orientation;
            this.cells = Collections.unmodifiableList(new ArrayList<Cell>(cells));
        }

        public int getChannelCount() {
            return channelCount;
        }

        public int getColumns() {
            return columns;
        }

        public int getRows() {
            return rows;
        }

        public Orientation getOrientation() {
            return orientation;
        }

        public List<Cell> getCells() {
            return cells;
        }
    }

    public static final class Cell {
        private final int channelId;
        private final int x;
        private final int y;
        private final int widthPx;
        private final int heightPx;

        private Cell(int channelId, int x, int y, int widthPx, int heightPx) {
            this.channelId = channelId;
            this.x = x;
            this.y = y;
            this.widthPx = widthPx;
            this.heightPx = heightPx;
        }

        public int getChannelId() {
            return channelId;
        }

        public int getX() {
            return x;
        }

        public int getY() {
            return y;
        }

        public int getWidthPx() {
            return widthPx;
        }

        public int getHeightPx() {
            return heightPx;
        }
    }

    public static final class FitRect {
        private final int offsetXPx;
        private final int offsetYPx;
        private final int widthPx;
        private final int heightPx;

        private FitRect(int offsetXPx, int offsetYPx, int widthPx, int heightPx) {
            this.offsetXPx = offsetXPx;
            this.offsetYPx = offsetYPx;
            this.widthPx = widthPx;
            this.heightPx = heightPx;
        }

        public int getOffsetXPx() {
            return offsetXPx;
        }

        public int getOffsetYPx() {
            return offsetYPx;
        }

        public int getWidthPx() {
            return widthPx;
        }

        public int getHeightPx() {
            return heightPx;
        }
    }
}
