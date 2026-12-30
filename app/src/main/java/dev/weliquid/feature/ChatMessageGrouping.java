package dev.weliquid.feature;

import android.view.View;
import android.view.ViewGroup;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;
import dev.weliquid.WexStore;

/** Shared group position for bubble materials and the native row's measured spacing. */
final class ChatMessageGrouping {
    private static final int MESSAGE_BODY = 0x7f090f58;
    private static final int AVATAR_SLOT = 0x7f090f43;
    static final String KEY_ENABLED = "chat_message_grouping_enabled";
    static final String KEY_GAP = "chat_message_group_gap_dp";
    static final int PREVIOUS = 1, NEXT = 2;
    private static final WeakHashMap<View, State> ROWS = new WeakHashMap<>();
    private static boolean enabled = true;
    private static int gap = 4;

    static boolean enabled() { return enabled; }

    static void refresh() {
        enabled = WexStore.INSTANCE.getBool(KEY_ENABLED, true);
        gap = BubbleSettings.readInt(KEY_GAP, 4, 2, 12);
    }

    static int position(View view) {
        if (!enabled) return 0;
        for (View current=view; current!=null;
             current=current.getParent() instanceof View ? (View)current.getParent() : null) {
            State state=ROWS.get(current);
            if(state!=null)return state.position;
        }
        return 0;
    }

    static float top(int position,float radius,float density) {
        return (position & PREVIOUS)==0 ? radius : Math.min(radius,4f*density);
    }

    static float bottom(int position,float radius,float density) {
        return (position & NEXT)==0 ? radius : Math.min(radius,4f*density);
    }

    static void radii(float[] out,float top,float bottom) {
        out[0]=out[1]=out[2]=out[3]=top;
        out[4]=out[5]=out[6]=out[7]=bottom;
    }

    static ViewGroup body(View row) {
        View body=row.findViewById(MESSAGE_BODY),slot=row.findViewById(AVATAR_SLOT);
        if(body instanceof ViewGroup&&slot!=null&&slot.getParent()==body)return (ViewGroup)body;
        return ChatMessageCards.nativeBody(row);
    }

    static boolean apply(View row,boolean previous,boolean next,boolean hiddenAvatar) {
        int position=enabled ? (previous?PREVIOUS:0)|(next?NEXT:0) : 0;
        if(position==0)return restore(row);
        boolean changed=false;
        State state=ROWS.get(row);
        if(state==null){state=new State();ROWS.put(row,state);}
        if(state.position!=position){state.position=position;row.invalidate();}
        View body=body(row),slot=row.findViewById(AVATAR_SLOT);
        if(!(body instanceof ViewGroup)||slot==null||slot.getParent()!=body)return state.restoreLayout();
        View content=ChatMessageCards.nativeColumn(row,(ViewGroup)body);
        ViewGroup group=(ViewGroup)body;
        boolean nativeColumn=content!=null;
        for(int i=0;!nativeColumn&&i<group.getChildCount();i++){
            View child=group.getChildAt(i);
            // Bind runs before measurement: visible content containers may still have zero height.
            if(child==slot||child.getVisibility()!=View.VISIBLE||!(child instanceof ViewGroup))continue;
            if(content!=null)return state.restoreLayout();
            content=child;
        }
        if(content==null||!(content.getLayoutParams() instanceof ViewGroup.MarginLayoutParams))return state.restoreLayout();
        if(state.content==null||state.content.get()!=content||state.slot.get()!=slot){changed=state.restoreLayout();state.capture(content,slot);}
        ViewGroup.MarginLayoutParams params=(ViewGroup.MarginLayoutParams)content.getLayoutParams();
        // Preserve newer host values and all horizontal constraints. Only shrink native 6dp gaps.
        if(params.topMargin!=state.writtenTop)state.top=params.topMargin;
        if(params.bottomMargin!=state.writtenBottom)state.bottom=params.bottomMargin;
        int half=Math.max(1,Math.round(gap*row.getResources().getDisplayMetrics().density/2f));
        int top=previous?Math.min(state.top,half):state.top;
        int bottom=next?Math.min(state.bottom,half):state.bottom;
        if(params.topMargin!=top||params.bottomMargin!=bottom){
            params.topMargin=top;params.bottomMargin=bottom;content.setLayoutParams(params);
            changed=true;
        }
        state.writtenTop=top;state.writtenBottom=bottom;
        ViewGroup.LayoutParams slotParams=slot.getLayoutParams();
        if(slotParams!=null){
            if(slotParams.height!=state.writtenHeight)state.slotHeight=slotParams.height;
            // Invisible repeated avatars must not keep the row at the 52dp avatar touch height.
            int height=next&&hiddenAvatar?0:state.slotHeight;
            if(slotParams.height!=height){slotParams.height=height;slot.setLayoutParams(slotParams);changed=true;}
            state.writtenHeight=height;
        }
        return changed;
    }

    static boolean restore(View row) {
        State state=ROWS.remove(row);
        if(state==null)return false;
        boolean changed=state.restoreLayout();row.invalidate();return changed;
    }

    private static final class State {
        int position,top,bottom,writtenTop,writtenBottom,slotHeight,writtenHeight;
        WeakReference<View> content,slot;
        void capture(View content,View slot){
            this.content=new WeakReference<>(content);this.slot=new WeakReference<>(slot);
            ViewGroup.MarginLayoutParams params=(ViewGroup.MarginLayoutParams)content.getLayoutParams();
            top=writtenTop=params.topMargin;bottom=writtenBottom=params.bottomMargin;
            if(slot.getLayoutParams()!=null)slotHeight=writtenHeight=slot.getLayoutParams().height;
        }
        boolean restoreLayout(){
            boolean layoutChanged=false;
            View content=this.content==null?null:this.content.get(),slot=this.slot==null?null:this.slot.get();
            if(content!=null && content.getLayoutParams() instanceof ViewGroup.MarginLayoutParams){
                ViewGroup.MarginLayoutParams params=(ViewGroup.MarginLayoutParams)content.getLayoutParams();
                boolean changed=false;
                if(params.topMargin==writtenTop&&params.topMargin!=top){params.topMargin=top;changed=true;}
                if(params.bottomMargin==writtenBottom&&params.bottomMargin!=bottom){params.bottomMargin=bottom;changed=true;}
                if(changed){content.setLayoutParams(params);layoutChanged=true;}
            }
            if(slot!=null&&slot.getLayoutParams()!=null){
                ViewGroup.LayoutParams params=slot.getLayoutParams();
                if(params.height==writtenHeight&&params.height!=slotHeight){params.height=slotHeight;slot.setLayoutParams(params);layoutChanged=true;}
            }
            this.content=this.slot=null;
            return layoutChanged;
        }
    }
}
