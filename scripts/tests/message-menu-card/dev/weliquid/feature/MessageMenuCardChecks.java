package dev.weliquid.feature;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.TextView;
import com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout;
import com.tencent.mm.ui.conversation.ConversationListView;
import dev.weliquid.WexStore;
import com.tencent.mm.ui.widget.imageview.WeImageView;

public final class MessageMenuCardChecks {
    static int checks, clicks;
    static void check(boolean ok, String message) { checks++; if(!ok)throw new AssertionError(message); }
    static final class Fixture {
        final Context context=new Context();
        final ViewGroup content=new ViewGroup(context), body=new ViewGroup(context), row=new ViewGroup(context);
        final ChattingUILayout chat=new ChattingUILayout(context);
        final View anchor=new View(context);
        final ImageView arrow=new ImageView(context);
        final PopupWindow popup=new PopupWindow();
        Fixture(boolean multi) {
            chat.addView(anchor); content.addView(arrow); content.addView(body); body.addView(row);
            body.setId(MessageMenuCard.BODY); row.setId(multi?MessageMenuCard.ROW_FIRST:MessageMenuCard.ROW);
            arrow.setId(MessageMenuCard.ARROW_TOP); arrow.setAlpha(.7f);
            body.setBackground(new ColorDrawable(0xFF111111)); body.setPadding(8,2,8,2);
            content.layout(0,0,400,180); body.layout(0,8,400,180);
            item("复制");item("转发");item("删除");
            popup.setContentView(content);popup.setWidth(400);popup.setHeight(180);
        }
        ViewGroup item(String label) {
            ViewGroup item=new ViewGroup(context);item.setPadding(2,4,2,4);
            item.setBackground(new ColorDrawable(0xFF222222));item.setOnClickListener(()->clicks++);
            TextView title=new TextView(context);title.setText(label);title.setTextColor(ColorStateList.valueOf(0xFFFFFFFF));
            item.addView(title);item.addView(new WeImageView(context));row.addView(item);return item;
        }
    }

    public static void main(String[] args) {
        MessageMenuCard.init(); MessageMenuCard.init();
        for(boolean multi:new boolean[]{true,false}) {
            Fixture f=new Fixture(multi);
            Drawable original=f.body.getBackground();
            ViewGroup first=(ViewGroup)f.row.getChildAt(0);
            TextView title=(TextView)first.getChildAt(0);
            WeImageView icon=(WeImageView)first.getChildAt(1);
            Drawable originalItem=first.getBackground();
            ColorStateList originalText=title.getTextColors();
            check(MessageMenuCard.findBody(f.content)==f.body,"verified menu structure recognized");
            f.popup.showAtLocation(f.anchor,0,70,300);
            check(f.body.getBackground() instanceof PopupGlassSurface,"show hook dresses message popup");
            PopupGlassSurface glass=(PopupGlassSurface)f.body.getBackground();
            check(glass.source==f.chat,"backdrop is chat window instead of popup root");
            check(f.body.getPaddingLeft()==8 && f.body.getPaddingTop()==2,"host card padding retained");
            check(f.popup.getWidth()==400 && f.popup.getHeight()==180 && f.popup.updateCalls==0,"no menu resize or reposition");
            for(int i=0;i<f.row.getChildCount();i++) {
                View item=f.row.getChildAt(i);
                check(item.getBackground() instanceof RippleDrawable,"every action receives press feedback");
                item.performClick();
            }
            check(clicks==(multi?3:6),"host action listeners retained exactly once");
            check(title.getTextColors().getDefaultColor()==0xFF191919 && icon.getIconColor()==0xFF191919,"light card has readable host text and WeImageView icons");
            check(f.arrow.getAlpha()==0f && f.arrow.getVisibility()==View.VISIBLE,"pointer slot preserved without opaque triangle");
            int listeners=f.chat.getViewTreeObserver().listeners.size();
            MessageMenuCard.apply(f.popup,f.anchor);
            check(f.chat.getViewTreeObserver().listeners.size()==listeners,"repeated hooks do not duplicate listeners");
            f.chat.getViewTreeObserver().dispatchPreDraw();
            check(glass.invalidations==1,"host redraw invalidates popup backdrop");
            ViewGroup next=f.item("引用");
            f.content.getViewTreeObserver().dispatchPreDraw();
            check(next.getBackground() instanceof RippleDrawable,"new page of host actions also receives feedback");
            f.context.getResources().getConfiguration().uiMode=0x20; MessageMenuCard.refresh();
            check(glass.dark && title.getTextColors().getDefaultColor()==0xFFF2F2F2,"theme refresh uses dark ink palette");
            f.popup.dismiss();
            check(!glass.disposed,"exit animation retains material until detach");
            f.content.dispatchDetach();
            check(glass.disposed && f.body.getBackground()==original,"detach restores original and releases GPU surface");
            check(first.getBackground()==originalItem && title.getTextColors()==originalText && icon.getIconColor()==0xFFFFFFFF,"host backgrounds and colors restored");
            check(f.arrow.getAlpha()==.7f && !f.body.getClipToOutline(),"arrow and original clipping restored");
            check(f.chat.getViewTreeObserver().listeners.isEmpty() && f.content.getViewTreeObserver().listeners.isEmpty(),"all observers removed");
            f.content.dispatchAttach(); f.popup.showAtLocation(f.anchor,0,70,300);
            check(f.body.getBackground() instanceof PopupGlassSurface && f.body.getBackground()!=glass,"same popup can reopen with fresh surface");
            f.chat.dispatchDetach();
            check(f.body.getBackground()==original,"source window detach also restores popup");
        }
        Fixture other=new Fixture(true);
        MessageMenuCard.apply(other.popup,new View(other.context));
        check(!(other.body.getBackground() instanceof PopupGlassSurface),"identical menu outside chat excluded");
        other.arrow.setId(99);
        MessageMenuCard.apply(other.popup,other.anchor);
        check(!(other.body.getBackground() instanceof PopupGlassSurface),"unrelated popup with matching text excluded");
        Fixture red=new Fixture(true);
        TextView destructive=(TextView)((ViewGroup)red.row.getChildAt(2)).getChildAt(0);
        destructive.setTextColor(ColorStateList.valueOf(0xFFDD2222));
        MessageMenuCard.apply(red.popup,red.anchor);
        check(destructive.getTextColors().getDefaultColor()==0xFFDD2222,"semantic action color retained");
        Drawable external=new ColorDrawable(123);red.body.setBackground(external);
        MessageMenuCard.release(red.popup);
        check(red.body.getBackground()==external,"restore does not overwrite another owner background");
        ViewGroup decor=new ViewGroup(red.context);decor.addView(red.chat);
        check(MessageMenuCard.isChatAnchor(decor),"decor selection anchor recognizes visible chat");
        red.chat.setVisibility(View.GONE);
        check(!MessageMenuCard.isChatAnchor(decor),"hidden chat does not classify unrelated decor popup");
        Fixture attaching=new Fixture(true);attaching.content.attachedToWindow=false;
        MessageMenuCard.apply(attaching.popup,attaching.anchor);
        check(attaching.content.getViewTreeObserver().listeners.isEmpty(),"pre-show style waits for attached window observer");
        attaching.content.dispatchAttach();
        check(attaching.content.getViewTreeObserver().listeners.size()==1,"attach installs one menu observer");
        attaching.content.dispatchDetach();
        check(attaching.content.getViewTreeObserver().listeners.isEmpty(),"detach removes the attached observer");
        selectionMenus();
        momentsMenus();
        conversationMenu();
        System.out.println("GREEN message menu: "+checks+" assertions (host doubles)");
    }

    private static void selectionMenus() {
        var timeline = new android.app.Activity();
        InteractionGlass.timeline = timeline;
        Fixture sns = new Fixture(false);
        MessageMenuCard.apply(sns.popup, new View(timeline));
        check(sns.body.getBackground() instanceof PopupGlassSurface, "Moments actions accept a timeline anchor");
        MessageMenuCard.release(sns.popup);

        Fixture chat = new Fixture(true);
        ViewGroup content = new ViewGroup(chat.context);
        var list = new androidx.recyclerview.widget.RecyclerView(chat.context);
        list.setId(MessageMenuCard.SELECTION_LIST);
        content.addView(list);
        PopupWindow menu = new PopupWindow();
        menu.setContentView(content);
        MessageMenuCard.apply(menu, chat.anchor);
        check(list.getBackground() == null, "a list without a pointer is excluded");
        ImageView pointer = new ImageView(chat.context);
        pointer.setId(MessageMenuCard.ARROW_BOTTOM);
        content.addView(pointer);
        MessageMenuCard.apply(menu, new View(new android.app.Activity()));
        check(list.getBackground() == null, "unrelated text selection is excluded");
        MessageMenuCard.apply(menu, chat.anchor);
        check(list.getBackground() instanceof PopupGlassSurface, "empty editor list styled before binding");
        TextView paste = new TextView(chat.context);
        paste.setText("粘贴");
        paste.setTextColor(ColorStateList.valueOf(0xffffffff));
        paste.setOnClickListener(() -> clicks++);
        list.addView(paste);
        content.getViewTreeObserver().dispatchPreDraw();
        check(paste.getBackground() instanceof RippleDrawable && paste.getTextColors().getDefaultColor() == 0xff191919,
                "later editor items receive ripple and ink");
        int before = clicks;
        paste.performClick();
        check(clicks == before + 1, "editor action retained");
        MessageMenuCard.release(menu);
        check(pointer.getAlpha() == 1f && list.getBackground() == null && paste.getBackground() == null,
                "selection popup restores its pointer, list and items");
        MessageMenuCard.apply(menu, new View(timeline));
        check(list.getBackground() instanceof PopupGlassSurface, "Moments selection list recognized");
        MessageMenuCard.release(menu);
        InteractionGlass.timeline = null;
    }

    private static void momentsMenus() {
        var timeline = new android.app.Activity();
        InteractionGlass.timeline = timeline;
        WexStore.INSTANCE.putBool(MessageMenuCard.KEY_HOME_GLASS, false);
        MessageMenuCard.refresh();
        for (int count : new int[]{1, 3, 4}) {
            var wrapper = new kc5.c5(timeline);
            var list = new kc5.y3(timeline);
            wrapper.addView(list);
            var popup = new PopupWindow();
            popup.setContentView(wrapper);
            View anchor = new View(timeline);
            list.setAdapter(new ym5.q(0));
            MessageMenuCard.apply(popup, anchor);
            check(list.getBackground() == null, "empty list excluded");
            list.setAdapter(new ym5.q(count));
            MessageMenuCard.apply(popup, anchor);
            check(list.getBackground() instanceof PopupGlassSurface surface
                    && "message_menu".equals(surface.component) && list.getClipToOutline(),
                    "Moments uses rounded message material for " + count + " actions");
            Drawable selector = new ColorDrawable(123);
            list.setSelector(selector);
            TextView label = new TextView(timeline);
            label.setTextColor(ColorStateList.valueOf(0xFF111111));
            list.addView(label);
            wrapper.getViewTreeObserver().dispatchPreDraw();
            check(list.getSelector() instanceof RippleDrawable, "late selector still has press feedback");
            timeline.getResources().getConfiguration().uiMode = 0x20;
            MessageMenuCard.refresh();
            check(label.getTextColors().getDefaultColor() == 0xFFF2F2F2, "dark menu stays readable");
            WexStore.INSTANCE.putBool(MessageMenuCard.KEY_CHAT_GLASS, false);
            MessageMenuCard.refresh();
            check(list.getBackground() == null && list.getSelector() == selector,
                    "message switch releases the surface and restores the late host selector");
            WexStore.INSTANCE.putBool(MessageMenuCard.KEY_CHAT_GLASS, true);
            timeline.getResources().getConfiguration().uiMode = 0;
            MessageMenuCard.refresh();
        }
        WexStore.INSTANCE.putBool(MessageMenuCard.KEY_HOME_GLASS, true);
        MessageMenuCard.refresh();
        InteractionGlass.timeline = null;
    }

    private static void conversationMenu() {
        Context context = new Context();
        ViewGroup home = new ViewGroup(context);
        ConversationListView conversations = new ConversationListView(context);
        View selected = new View(context);
        conversations.addView(selected);
        home.addView(conversations);
        kc5.c5 wrapper = new kc5.c5(context);
        kc5.y3 rows = new kc5.y3(context);
        wrapper.addView(rows);
        wrapper.setPadding(9, 10, 11, 12);
        Drawable original = new ColorDrawable(0xFFFFFFFF) {
            @Override public boolean getPadding(Rect out) {
                out.left = 9; out.top = 10; out.right = 11; out.bottom = 12;
                return true;
            }
        };
        Drawable originalSelector = new ColorDrawable(0xFF333333);
        wrapper.setBackground(original);
        rows.setSelector(originalSelector);
        rows.setAdapter(new ym5.q());
        int before = clicks;
        rows.setItemClick(() -> clicks++);
        PopupWindow popup = new PopupWindow();
        popup.setContentView(wrapper);
        popup.setWidth(260);
        popup.setHeight(180);
        MessageMenuCard.apply(popup, new View(context));
        check(rows.getBackground() == null, "same list menu outside conversation list is excluded");
        popup.showAtLocation(selected, 0, 100, 300);
        check(rows.getBackground() instanceof PopupGlassSurface && ((PopupGlassSurface) rows.getBackground()).source == home,
                "conversation popup styles the list over the home window backdrop");
        Rect padding = new Rect();
        check(wrapper.getBackground() != original && wrapper.getBackground().getPadding(padding)
                && padding.left == 9 && padding.bottom == 12 && wrapper.getPaddingRight() == 11,
                "transparent wrapper preserves native measurement insets");
        check(rows.getSelector() instanceof RippleDrawable && popup.getWidth() == 260 && popup.getHeight() == 180
                && popup.updateCalls == 0, "native list selection highlights every row without resizing the popup");
        check(rows.getElevation() == 4f * rows.getResources().getDisplayMetrics().density
                && !wrapper.getClipChildren() && !wrapper.getClipToPadding() && rows.getClipToOutline(),
                "the card shadow can reach the existing outer margin while the list stays rounded");
        Drawable glass = rows.getBackground();
        WexStore.INSTANCE.putBool(MessageMenuCard.KEY_HOME_SHADOW, false);
        MessageMenuCard.refresh();
        check(rows.getBackground() == glass && rows.getElevation() == 0f && wrapper.getClipToPadding(),
                "shadow switch restores clipping while leaving the card active");
        WexStore.INSTANCE.putBool(MessageMenuCard.KEY_HOME_SHADOW, true);
        MessageMenuCard.refresh();
        check(rows.getBackground() == glass && rows.getElevation() > 0f, "shadow switch reapplies elevation");
        TextView item = new TextView(context);
        item.setTextColor(ColorStateList.valueOf(0xFFFFFFFF));
        Drawable rowBackground = new ColorDrawable(0xFFFFFFFF);
        item.setBackground(rowBackground);
        rows.addView(item);
        wrapper.getViewTreeObserver().dispatchPreDraw();
        check(item.getBackground() == null && item.getTextColors().getDefaultColor() == 0xFF191919,
                "rows mounted after show expose the glass and use readable ink");
        Drawable reboundBackground = new ColorDrawable(0xFFFF0000);
        item.setBackground(reboundBackground);
        wrapper.getViewTreeObserver().dispatchPreDraw();
        check(item.getBackground() == null, "rebound rows cannot cover the glass with the native fill");
        rows.performItemClick();
        check(clicks == before + 1, "native list item click is retained");
        popup.dismiss();
        wrapper.dispatchDetach();
        check(wrapper.getBackground() == original && rows.getSelector() == originalSelector
                && item.getBackground() == reboundBackground, "close restores wrapper, list selector, and latest native row fill");
        check(rows.getElevation() == 0f && wrapper.getClipChildren() && wrapper.getClipToPadding()
                && rows.getOutlineSpotShadowColor() == 0, "close restores original shadow and clipping");

        wrapper.dispatchAttach();
        popup.showAtLocation(selected, 0, 100, 300);
        WexStore.INSTANCE.putBool(MessageMenuCard.KEY_HOME_GLASS, false);
        MessageMenuCard.refresh();
        check(rows.getBackground() == null && wrapper.getBackground() == original && rows.getElevation() == 0f,
                "home glass switch restores a showing popup and removes its module shadow");
        popup.dismiss();
        popup.showAtLocation(selected, 0, 100, 300);
        check(rows.getBackground() == null, "disabled home popup stays native on the next show");
        Fixture chat = new Fixture(true);
        chat.popup.showAtLocation(chat.anchor, 0, 100, 300);
        check(chat.body.getBackground() instanceof PopupGlassSurface, "home switch does not disable chat glass");
        WexStore.INSTANCE.putBool(MessageMenuCard.KEY_CHAT_GLASS, false);
        MessageMenuCard.refresh();
        check(!(chat.body.getBackground() instanceof PopupGlassSurface), "chat glass switch restores the open chat popup");
        WexStore.INSTANCE.putBool(MessageMenuCard.KEY_HOME_GLASS, true);
        MessageMenuCard.refresh();
        popup.dismiss();
        popup.showAtLocation(selected, 0, 100, 300);
        check(rows.getBackground() instanceof PopupGlassSurface, "home glass can be reenabled without a process restart");
        wrapper.dispatchDetach();
    }
}
