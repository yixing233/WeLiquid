package dev.weliquid.feature;

final class ChatMessageGrouping {
    static int value;
    static int position(android.view.View view){return value;}
    static float top(int position,float radius,float density){return (position&1)==0?radius:Math.min(radius,4f*density);}
    static float bottom(int position,float radius,float density){return (position&2)==0?radius:Math.min(radius,4f*density);}
    static void radii(float[] output, float top, float bottom) {
        output[0] = output[1] = output[2] = output[3] = top;
        output[4] = output[5] = output[6] = output[7] = bottom;
    }
}
