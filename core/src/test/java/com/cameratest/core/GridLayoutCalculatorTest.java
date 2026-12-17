package com.cameratest.core;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class GridLayoutCalculatorTest {
    @Test
    public void portraitLayoutsForOneThroughSix() {
        int[] expectedColumns = {1, 1, 2, 2, 2, 2};
        int[] expectedRows = {1, 2, 2, 2, 3, 3};
        for (int count = 1; count <= 6; count++) {
            GridLayoutCalculator.GridLayout layout =
                    GridLayoutCalculator.calculate(count, 1080, 1920);
            assertEquals(expectedColumns[count - 1], layout.getColumns());
            assertEquals(expectedRows[count - 1], layout.getRows());
            assertEquals(count, layout.getCells().size());
            assertEquals(GridLayoutCalculator.Orientation.PORTRAIT, layout.getOrientation());
        }
    }

    @Test
    public void landscapeLayoutsForOneThroughSix() {
        int[] expectedColumns = {1, 2, 2, 2, 3, 3};
        int[] expectedRows = {1, 1, 2, 2, 2, 2};
        for (int count = 1; count <= 6; count++) {
            GridLayoutCalculator.GridLayout layout =
                    GridLayoutCalculator.calculate(count, 1920, 1080);
            assertEquals(expectedColumns[count - 1], layout.getColumns());
            assertEquals(expectedRows[count - 1], layout.getRows());
            assertEquals(count, layout.getCells().size());
            assertEquals(GridLayoutCalculator.Orientation.LANDSCAPE, layout.getOrientation());
        }
    }

    @Test
    public void integerRemaindersKeepCellsInsideAvailableArea() {
        GridLayoutCalculator.GridLayout layout = GridLayoutCalculator.calculate(6, 1000, 701);
        for (GridLayoutCalculator.Cell cell : layout.getCells()) {
            assertTrue(cell.getX() >= 0);
            assertTrue(cell.getY() >= 0);
            assertTrue(cell.getX() + cell.getWidthPx() <= 1000);
            assertTrue(cell.getY() + cell.getHeightPx() <= 701);
            assertTrue(cell.getWidthPx() > 0 && cell.getHeightPx() > 0);
        }
    }

    @Test
    public void fitCenter4By3IntoWideCellLetterboxesWithoutCropping() {
        GridLayoutCalculator.FitRect rect = GridLayoutCalculator.fitCenter(1600, 900, 640, 480);
        assertEquals(1200, rect.getWidthPx());
        assertEquals(900, rect.getHeightPx());
        assertEquals(200, rect.getOffsetXPx());
        assertEquals(0, rect.getOffsetYPx());
        assertAspectPreserved(rect, 640, 480);
    }

    @Test
    public void fitCenter16By9IntoTallCellAddsVerticalBars() {
        GridLayoutCalculator.FitRect rect = GridLayoutCalculator.fitCenter(800, 800, 1920, 1080);
        assertEquals(800, rect.getWidthPx());
        assertEquals(450, rect.getHeightPx());
        assertEquals(0, rect.getOffsetXPx());
        assertEquals(175, rect.getOffsetYPx());
        assertAspectPreserved(rect, 1920, 1080);
    }

    @Test
    public void extremeAspectRatioRemainsInsideCell() {
        GridLayoutCalculator.FitRect rect = GridLayoutCalculator.fitCenter(100, 1000, 1, 10000);
        assertTrue(rect.getWidthPx() >= 1);
        assertTrue(rect.getHeightPx() <= 1000);
        assertTrue(rect.getWidthPx() <= 100);
    }

    @Test
    public void changedCellSizeIsRecomputed() {
        GridLayoutCalculator.FitRect small = GridLayoutCalculator.fitCenter(320, 240, 640, 480);
        GridLayoutCalculator.FitRect large = GridLayoutCalculator.fitCenter(640, 480, 640, 480);
        assertEquals(320, small.getWidthPx());
        assertEquals(640, large.getWidthPx());
    }

    @Test(expected = IllegalArgumentException.class)
    public void zeroCellWidthRejected() {
        GridLayoutCalculator.fitCenter(0, 100, 100, 100);
    }

    @Test(expected = IllegalArgumentException.class)
    public void negativeSourceHeightRejected() {
        GridLayoutCalculator.fitCenter(100, 100, 100, -1);
    }

    @Test(expected = IllegalArgumentException.class)
    public void zeroGridChannelsRejected() {
        GridLayoutCalculator.calculate(0, 100, 100);
    }

    @Test(expected = IllegalArgumentException.class)
    public void sevenGridChannelsRejected() {
        GridLayoutCalculator.calculate(7, 100, 100);
    }

    @Test(expected = IllegalArgumentException.class)
    public void invalidAvailableSizeRejected() {
        GridLayoutCalculator.calculate(1, -1, 100);
    }

    private static void assertAspectPreserved(GridLayoutCalculator.FitRect rect,
                                               int sourceWidth, int sourceHeight) {
        double sourceRatio = (double) sourceWidth / sourceHeight;
        double actualRatio = (double) rect.getWidthPx() / rect.getHeightPx();
        assertTrue(Math.abs(actualRatio - sourceRatio) / sourceRatio <= 0.01d);
    }
}
