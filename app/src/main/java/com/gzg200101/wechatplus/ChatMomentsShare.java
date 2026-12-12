package com.gzg200101.wechatplus;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;

/**
 * First functional share action: the user explicitly long-presses a chat text
 * bubble, then chooses the injected menu item. Text is read only on that click
 * and passed to WeChat's native Moments composer. No message DB access or auto-post.
 *
 * Exact mapping: WeChat 8.0.80 Play build 3202.
 */
public final class ChatMomentsShare {
    private static final String TAG = "ChatMomentsShare";
    private static final String POPUP_CONTENT_CLASS = "gl5.d5";
    private static final String ITEM_TAG = "wechatplus_chat_moments_share";
    private static final String BUBBLE_CLASS = "com.tencent.mm.ui.widget.MMNeat7extView";
    private static volatile WeakReference<TextView> selectedText =
            new WeakReference<>(null);
    private static volatile long selectedAt;

    private ChatMomentsShare() { }

    /** Remember only the selected message TextView; do not read its contents here. */
    public static void onLongPress(View target) {
        selectedText = new WeakReference<>(null);
        selectedAt = 0L;
        if (target == null) return;
        try {
            TextView candidate = findSelectedBubbleText(target);
            if (candidate == null || !insideChatItem(candidate)) return;
            selectedText = new WeakReference<>(candidate);
            selectedAt = SystemClock.uptimeMillis();
        } catch (Throwable ignored) {
            selectedText = new WeakReference<>(null);
            selectedAt = 0L;
        }
    }

    /** Inject beside the native "收藏" item, before and after PopupWindow show. */
    public static void preparePopup(PopupWindow popup) {
        if (popup == null) return;
        View root = popup.getContentView();
        TextView selected = selectedText.get();
        if (root == null || selected == null || !selected.isAttachedToWindow()
                || SystemClock.uptimeMillis() - selectedAt > 3000L
                || !POPUP_CONTENT_CLASS.equals(root.getClass().getName())) return;
        try {
            if (root.findViewWithTag(ITEM_TAG) != null) return;
            TextView favoriteLabel = findLabel(root, "收藏", new int[]{0});
            if (favoriteLabel == null) return;
            ViewGroup nativeItem = clickableAncestor(favoriteLabel);
            if (nativeItem == null || !(nativeItem.getParent() instanceof LinearLayout)) return;
            LinearLayout row = (LinearLayout) nativeItem.getParent();

            LinearLayout item = new MatchedWidthItem(nativeItem, row);
            item.setTag(ITEM_TAG);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setMinimumWidth(nativeItem.getMinimumWidth());
            item.setMinimumHeight(nativeItem.getMinimumHeight());
            copyPadding(nativeItem, item);
            Drawable background = nativeItem.getBackground();
            try {
                if (background != null && background.getConstantState() != null) {
                    item.setBackground(background.getConstantState()
                            .newDrawable(root.getResources()).mutate());
                }
            } catch (Throwable ignored) { }
            item.setClickable(true);
            item.setFocusable(true);
            item.setEnabled(true);
            item.setContentDescription("分享到朋友圈");

            ImageView icon = new ImageView(root.getContext());
            icon.setImageResource(android.R.drawable.ic_menu_share);
            icon.setColorFilter(favoriteLabel.getCurrentTextColor());
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int iconSize = dp(root, 24);
            ImageView nativeIcon = findIcon(nativeItem, new int[]{0});
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(iconSize, iconSize);
            if (nativeIcon != null && nativeIcon.getLayoutParams() != null) {
                ViewGroup.LayoutParams lp = nativeIcon.getLayoutParams();
                if (lp.width > 0) iconParams.width = lp.width;
                if (lp.height > 0) iconParams.height = lp.height;
            }
            iconParams.gravity = Gravity.CENTER_HORIZONTAL;
            iconParams.bottomMargin = dp(root, 4);
            item.addView(icon, iconParams);

            TextView title = new TextView(root.getContext());
            title.setText("分享到朋友圈");
            title.setTextColor(favoriteLabel.getTextColors());
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, favoriteLabel.getTextSize());
            title.setTypeface(favoriteLabel.getTypeface());
            title.setGravity(favoriteLabel.getGravity());
            title.setIncludeFontPadding(favoriteLabel.getIncludeFontPadding());
            title.setMaxLines(1);
            title.setMinHeight(favoriteLabel.getMinimumHeight());
            title.setMinWidth(favoriteLabel.getMinimumWidth());
            title.setPadding(favoriteLabel.getPaddingLeft(), favoriteLabel.getPaddingTop(),
                    favoriteLabel.getPaddingRight(), favoriteLabel.getPaddingBottom());
            LinearLayout.LayoutParams titleParams =
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            titleParams.gravity = Gravity.CENTER_HORIZONTAL;
            item.addView(title, titleParams);

            item.setOnClickListener(v -> {
                try { popup.dismiss(); } catch (Throwable ignored) { }
                shareSelected(root);
            });

            ViewGroup.LayoutParams original = nativeItem.getLayoutParams();
            LinearLayout.LayoutParams params = original instanceof LinearLayout.LayoutParams
                    ? new LinearLayout.LayoutParams((LinearLayout.LayoutParams) original)
                    : new LinearLayout.LayoutParams(dp(root, 64),
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            row.addView(item, row.indexOfChild(nativeItem) + 1, params);
            android.util.Log.i(TAG, "native chat menu item inserted build=3202");
        } catch (Throwable error) {
            android.util.Log.w(TAG, "menu insertion skipped kind="
                    + error.getClass().getSimpleName());
        }
    }

    /** Read the chosen bubble text only after the user taps our menu item. */
    private static void shareSelected(View root) {
        TextView bubble = selectedText.get();
        if (bubble == null || !bubble.isAttachedToWindow()
                || SystemClock.uptimeMillis() - selectedAt > 8000L) {
            toast(root, "请重新长按一条文字消息");
            return;
        }
        CharSequence value = bubble.getText();
        String text = value == null ? "" : value.toString();
        if (text.trim().isEmpty()) {
            toast(root, "这条消息没有可分享的文字");
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setComponent(new ComponentName("com.tencent.mm",
                    "com.tencent.mm.ui.tools.ShareToTimeLineUI"));
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_TEXT, text);
            Context context = root.getContext();
            Context launchContext = context;
            while (launchContext instanceof ContextWrapper
                    && !(launchContext instanceof Activity)) {
                Context next = ((ContextWrapper) launchContext).getBaseContext();
                if (next == launchContext) break;
                launchContext = next;
            }
            if (launchContext instanceof Activity) {
                ((Activity) launchContext).startActivity(intent);
            } else {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            android.util.Log.i(TAG, "native Moments composer launch requested textLength="
                    + text.length());
        } catch (Throwable error) {
            android.util.Log.w(TAG, "native Moments composer launch failed kind="
                    + error.getClass().getSimpleName());
            toast(root, "暂时无法打开微信朋友圈编辑页");
        }
    }

    private static TextView findSelectedBubbleText(View target) {
        View current = target;
        for (int level = 0; current != null && level < 5; level++) {
            TextView found = findBubbleInTree(current, new int[]{0});
            if (found != null) return found;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    private static TextView findBubbleInTree(View view, int[] visited) {
        if (view == null || visited[0]++ >= 120) return null;
        if (view instanceof TextView && BUBBLE_CLASS.equals(view.getClass().getName())) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findBubbleInTree(group.getChildAt(i), visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean insideChatItem(View view) {
        View current = view;
        for (int i = 0; current != null && i < 10; i++) {
            String name = current.getClass().getName();
            if (name.startsWith("com.tencent.mm.ui.chatting.viewitems.")) return true;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    private static TextView findLabel(View view, String label, int[] visited) {
        if (view == null || visited[0]++ >= 120) return null;
        if (view instanceof TextView && label.contentEquals(((TextView) view).getText())) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findLabel(group.getChildAt(i), label, visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static ViewGroup clickableAncestor(View view) {
        View current = view;
        for (int i = 0; current != null && i < 5; i++) {
            if (current instanceof ViewGroup && current.isClickable()) {
                return (ViewGroup) current;
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    private static ImageView findIcon(View view, int[] visited) {
        if (view == null || visited[0]++ >= 60) return null;
        if (view instanceof ImageView && ((ImageView) view).getDrawable() != null) {
            return (ImageView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ImageView found = findIcon(group.getChildAt(i), visited);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void copyPadding(View from, View to) {
        to.setPadding(from.getPaddingLeft(), from.getPaddingTop(),
                from.getPaddingRight(), from.getPaddingBottom());
    }

    private static int dp(View view, float value) {
        return (int) (view.getResources().getDisplayMetrics().density * value + 0.5f);
    }

    private static void toast(View root, String message) {
        try { Toast.makeText(root.getContext(), message, Toast.LENGTH_SHORT).show(); }
        catch (Throwable ignored) { }
    }

    /** Keeps the inserted item the same measured width as the native template. */
    private static final class MatchedWidthItem extends LinearLayout {
        private final View template;
        private final LinearLayout row;
        MatchedWidthItem(View template, LinearLayout row) {
            super(template.getContext());
            this.template = template;
            this.row = row;
        }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            ViewGroup.LayoutParams own = getLayoutParams();
            if (row.getOrientation() == LinearLayout.HORIZONTAL
                    && template.getParent() == row
                    && own instanceof LinearLayout.LayoutParams
                    && own.width == ViewGroup.LayoutParams.WRAP_CONTENT
                    && ((LinearLayout.LayoutParams) own).weight == 0f
                    && View.MeasureSpec.getMode(widthSpec) != View.MeasureSpec.EXACTLY) {
                int width = template.getMeasuredWidth();
                if (width > 0) {
                    if (View.MeasureSpec.getMode(widthSpec) == View.MeasureSpec.AT_MOST) {
                        width = Math.min(width, View.MeasureSpec.getSize(widthSpec));
                    }
                    if (width > 0) widthSpec = View.MeasureSpec.makeMeasureSpec(
                            width, View.MeasureSpec.EXACTLY);
                }
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }
}
