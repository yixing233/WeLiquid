package dev.weliquid.feature;

final class ChatMessageGrouping {
    static int value;
    static int position(android.view.View view){return value;}
    static float top(int position,float radius,float density){return (position&1)==0?radius:Math.min(radius,4f*density);}
    static float bottom(int position,float radius,float density){return (position&2)==0?radius:Math.min(radius,4f*density);}
}
