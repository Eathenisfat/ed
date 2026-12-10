package app.tether;

/** Works out where on the PC screen a touch landed, as fractions from 0 to 1. */
final class TouchMapper {
    private TouchMapper() {}

    /**
     * The picture is drawn centred and scaled to fit the view (FIT_CENTER).
     * Returns {x, y} as fractions of the picture, or null if the touch was on the empty border.
     */
    static float[] toFraction(float viewW, float viewH, float imageW, float imageH, float touchX, float touchY) {
        if (viewW <= 0 || viewH <= 0 || imageW <= 0 || imageH <= 0) return null;
        float scale = Math.min(viewW / imageW, viewH / imageH);
        float drawnW = imageW * scale;
        float drawnH = imageH * scale;
        float left = (viewW - drawnW) / 2f;
        float top = (viewH - drawnH) / 2f;
        float fx = (touchX - left) / drawnW;
        float fy = (touchY - top) / drawnH;
        if (fx < 0 || fx > 1 || fy < 0 || fy > 1) return null;
        return new float[] {fx, fy};
    }
}
