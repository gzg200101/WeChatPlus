package com.gzg200101.wechatplus;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.lang.ref.WeakReference;

/**
 * Per-message time overlay for the verified WeChat 8.0.80 chat row.
 * Adapted with attribution to the MIT-licensed ZilinVchat project (Copyright (c) 2026 zilin).
 * This implementation intentionally keeps WeChat's native time header and only adds a
 * small local-time label directly below each message bubble for rows with an unambiguous message tag.
 */
public final class ChatTimestamp {
    private static final String AVATAR_CLASS = "com.tencent.mm.ui.chatting.view.ChattingAvatarImageView";
    private static final String MESSAGE_CLASS = "com.tencent.mm.storage.f9";
    private static final String WRAPPER_PREFIX = "com.tencent.mm.ui.chatting.viewitems.";
    private static volatile boolean enabled;
    private static volatile boolean seconds = true;
    private static final Map<Class<?>, Map<String, Field>> FIELD_CACHE = new HashMap<>();
    private static final Map<View, State> STATES = new java.util.WeakHashMap<>();

    private ChatTimestamp() {}

    public static void configure(boolean on, boolean showSeconds) {
        enabled = on;
        seconds = showSeconds;
    }

    public static boolean isRow(View view) {
        return view instanceof ViewGroup && findAvatar(view) != null;
    }

    private static View findAvatar(View root) {
        if (root == null) return null;
        if (AVATAR_CLASS.equals(root.getClass().getName())) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findAvatar(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    public static View rowFromArg(Object value) {
        if (value instanceof View && isRow((View) value)) return (View) value;
        if (value == null) return null;
        Object item = field(value, "itemView");
        if (item instanceof View && isRow((View) item)) return (View) item;
        item = field(value, "convertView");
        if (item instanceof View && isRow((View) item)) return (View) item;
        int budget = 40;
        for (Class<?> c = value.getClass(); c != null && c != Object.class && budget > 0;
             c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (--budget < 0) break;
                if (Modifier.isStatic(f.getModifiers()) || !View.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Object candidate = f.get(value);
                    if (candidate instanceof View && isRow((View) candidate)) return (View) candidate;
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    /**
     * Walk the currently displayed WeChat hierarchy and update the smallest
     * container that contains both an avatar and an identifiable message tag.
     */
    public static void updateVisibleRows(View root) {
        if (!enabled || root == null) return;
        scanVisibleRows(root);
    }

    private static void scanVisibleRows(View view) {
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        if (findAvatar(group) != null && resolveMessage(group, group, -1, -1) != null) {
            update(group);
            return;
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child != null && child.getVisibility() == View.VISIBLE) {
                scanVisibleRows(child);
            }
        }
    }

    public static void restore(View row) {
        if (row == null) return;
        State state;
        synchronized (STATES) { state = STATES.remove(row); }
        if (state != null) state.restore(row);
    }

    public static void update(View row) {
        if (!isRow(row)) return;
        if (!enabled) { restore(row); return; }
        try {
            apply(row);
        } catch (Throwable error) {
            android.util.Log.e("WeChatAntiRecall", "exact time row update failed: "
                    + row.getClass().getName() + " id=" + row.getId(), error);
            restore(row);
        }
    }

    private static void apply(View row) {
        boolean domestic = row.getId() == 0x7f0a0ffa;
        int contentId = domestic ? 0x7f0a0f7b : 0x7f0a0f72;
        int avatarId = domestic ? 0x7f0a0f63 : 0x7f0a0f5a;
        int maskId = domestic ? 0x7f0a0f66 : 0x7f0a0f5d;
        int timeId = domestic ? 0x7f0a10b2 : 0x7f0a10a9;

        Object holder = row.getTag();
        View content = row.findViewById(contentId);
        if (content == null) content = row;
        Object avatarObject = field(holder, "avatarIV");
        View avatar = avatarObject instanceof View ? (View) avatarObject : row.findViewById(avatarId);
        if (avatar == null || !AVATAR_CLASS.equals(avatar.getClass().getName())) {
            avatar = findAvatar(row);
        }
        Object bubbleObject = field(holder, "b");
        View bubble = bubbleObject instanceof View ? (View) bubbleObject : row.findViewById(domestic ? 0x7f0a0f7e : 0x7f0a0f75);
        if (bubble == null || !belongs(bubble, row)) bubble = content;
        Object timeObject = field(holder, "timeTV");
        TextView nativeTime = timeObject instanceof TextView ? (TextView) timeObject : null;
        if (nativeTime == null) {
            View found = row.findViewById(timeId);
            if (found instanceof TextView) nativeTime = (TextView) found;
        }
        if (content == null || avatar == null || bubble == null
                || !belongs(content, row) || !belongs(avatar, content)
                || !AVATAR_CLASS.equals(avatar.getClass().getName())
                || !belongs(bubble, row)
                || (nativeTime != null && !belongs(nativeTime, row))) {
            android.util.Log.w("WeChatAntiRecall", "exact time views not resolved: row="
                    + row.getClass().getName() + " id=" + row.getId()
                    + " content=" + (content != null) + " avatar=" + (avatar != null)
                    + " nativeTime=" + (nativeTime != null));
            restore(row);
            return;
        }

        Object message = resolveMessage(row, content, avatarId, maskId);
        if (message == null) {
            android.util.Log.w("WeChatAntiRecall", "exact time message tag not resolved: row="
                    + row.getClass().getName() + " id=" + row.getId());
            restore(row);
            return;
        }
        Object rawTime = field(message, "field_createTime");
        if (!(rawTime instanceof Long)) {
            android.util.Log.w("WeChatAntiRecall", "exact time createTime field missing: "
                    + message.getClass().getName());
            restore(row);
            return;
        }
        long millis = (Long) rawTime;
        if (millis < 946684800000L || millis > 4102444800000L) { restore(row); return; }

        String label = format(millis, System.currentTimeMillis(), seconds);
        State state;
        synchronized (STATES) {
            state = STATES.get(row);
            if (state != null && (state.avatar.get() != bubble || state.content.get() != content
                    || state.nativeTime.get() != nativeTime)) {
                STATES.remove(row);
                state.restore(row);
                state = null;
            }
            if (state == null) {
                state = new State(row, content, bubble, nativeTime);
                STATES.put(row, state);
                row.getOverlay().add(state.label);
                row.addOnLayoutChangeListener(LAYOUT);
            }
        }
        int color = nativeTime != null ? nativeTime.getCurrentTextColor() : Color.GRAY;
        state.label.update(label, Color.argb(210, Color.red(color), Color.green(color), Color.blue(color)));
        state.value = label;
        state.reserveAndDraw(row);
    }

    private static final View.OnLayoutChangeListener LAYOUT = (view, l, t, r, b, ol, ot, or, ob) -> {
        State state;
        synchronized (STATES) { state = STATES.get(view); }
        if (state != null) state.reserveAndDraw(view);
    };

    /** Resolve the native message bound to the chat row containing a touched media view. */
    public static Object messageForView(View target) {
        // MVVM media widgets in WeChat 8.0.80 can sit inside a chat-item
        // wrapper that does not contain the legacy avatar view. Do not require
        // isRow() for this read-only lookup: inspect only the touched view and
        // its bounded ancestor chain, accepting only the verified native f9
        // message wrapper handled by messageFromTag().
        int depth = 0;
        for (View current = target; current != null && depth++ < 14;
             current = current.getParent() instanceof View ? (View) current.getParent() : null) {
            Object tag = current.getTag();
            Object message = messageFromTag(tag);
            if (message == null) message = messageFromVideoTag(tag);
            if (message != null) return message;
            if (current instanceof ViewGroup) {
                message = resolveMessage(current, current, -1, -1);
                if (message != null) return message;
            }
        }
        return null;
    }

    private static Object resolveMessage(View row, View content, int avatarId, int maskId) {
        // WeChat 8.0.80 has two holder layouts. Prefer the holder's bound message
        // controls; scanning arbitrary long-clickable descendants can find nested
        // quote/emoji controls and reject an otherwise valid text row as ambiguous.
        Object holder = row.getTag();
        boolean domestic = row.getId() == 0x7f0a0ffa;
        int bubbleId = domestic ? 0x7f0a0f7e : 0x7f0a0f75;
        Object bubble = field(holder, "b");
        if (bubble instanceof View && belongs((View) bubble, content)
                && ((View) bubble).getId() == bubbleId) {
            Object message = messageFromTag(((View) bubble).getTag());
            if (message != null) return message;
        }
        Object clickArea = field(holder, "clickArea");
        if (clickArea instanceof View && belongs((View) clickArea, content)) {
            Object message = messageFromTag(((View) clickArea).getTag());
            if (message != null) return message;
        }
        Candidate candidate = new Candidate();
        scan(content, candidate, avatarId, maskId, new int[]{100});
        return candidate.conflict ? null : candidate.message;
    }

    private static void scan(View view, Candidate candidate, int avatarId, int maskId, int[] budget) {
        if (view == null || budget[0]-- <= 0 || candidate.conflict
                || view.getVisibility() != View.VISIBLE || view.getId() == avatarId
                || view.getId() == maskId) return;
        if (view.isLongClickable()) {
            Object message = messageFromTag(view.getTag());
            if (message != null) {
                if (candidate.message != null && candidate.message != message) candidate.conflict = true;
                else candidate.message = message;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount() && budget[0] > 0 && !candidate.conflict; i++) {
                scan(group.getChildAt(i), candidate, avatarId, maskId, budget);
            }
        }
    }

    private static final class Candidate {
        Object message;
        boolean conflict;
    }

    /**
     * WeChat 8.0.80 video MVVM rows use gp5.bc tags. Its inherited c()
     * accessor returns the bound native f9 message. Invoke only this verified
     * zero-argument accessor, then apply the same strict message validation.
     */
    private static Object messageFromVideoTag(Object tag) {
        if (tag == null || !"gp5.bc".equals(tag.getClass().getName())) return null;
        try {
            java.lang.reflect.Method accessor = null;
            for (Class<?> type = tag.getClass(); type != null && type != Object.class;
                 type = type.getSuperclass()) {
                try {
                    accessor = type.getDeclaredMethod("c");
                    break;
                } catch (NoSuchMethodException ignored) { }
            }
            if (accessor == null || accessor.getParameterTypes().length != 0
                    || !MESSAGE_CLASS.equals(accessor.getReturnType().getName())) return null;
            accessor.setAccessible(true);
            Object message = accessor.invoke(tag);
            return isValidNativeMessage(message) ? message : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isValidNativeMessage(Object message) {
        if (message == null || !MESSAGE_CLASS.equals(message.getClass().getName())) return false;
        Object time = field(message, "field_createTime");
        Object direction = field(message, "field_isSend");
        if (!(time instanceof Long) || !(direction instanceof Integer)) return false;
        int sent = (Integer) direction;
        long millis = (Long) time;
        return (sent == 0 || sent == 1)
                && millis >= 946684800000L && millis <= 4102444800000L;
    }

    private static Object messageFromTag(Object tag) {
        if (tag == null || !tag.getClass().getName().startsWith(WRAPPER_PREFIX)) return null;
        Object message = field(field(field(tag, "a"), "d"), "b");
        return isValidNativeMessage(message) ? message : null;
    }

    private static Object field(Object object, String name) {
        if (object == null) return null;
        try {
            Field found = null;
            synchronized (FIELD_CACHE) {
                Map<String, Field> byName = FIELD_CACHE.get(object.getClass());
                if (byName == null) { byName = new HashMap<>(); FIELD_CACHE.put(object.getClass(), byName); }
                if (byName.containsKey(name)) found = byName.get(name);
                else {
                    for (Class<?> c = object.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                        try {
                            Field f = c.getDeclaredField(name);
                            if (!Modifier.isStatic(f.getModifiers())) { f.setAccessible(true); found = f; }
                            break;
                        } catch (NoSuchFieldException ignored) {}
                    }
                    byName.put(name, found);
                }
            }
            return found == null ? null : found.get(object);
        } catch (Throwable ignored) { return null; }
    }

    private static boolean belongs(View view, View ancestor) {
        for (int i = 0; view != null && i < 14; i++) {
            if (view == ancestor) return true;
            view = view.getParent() instanceof View ? (View) view.getParent() : null;
        }
        return false;
    }

    private static String format(long time, long now, boolean withSeconds) {
        Calendar message = Calendar.getInstance();
        Calendar current = Calendar.getInstance();
        message.setTimeInMillis(time);
        current.setTimeInMillis(now);
        boolean sameYear = message.get(Calendar.YEAR) == current.get(Calendar.YEAR);
        boolean sameDay = sameYear && message.get(Calendar.DAY_OF_YEAR) == current.get(Calendar.DAY_OF_YEAR);
        String clock = withSeconds ? "HH:mm:ss" : "HH:mm";
        String pattern = sameDay ? clock : (sameYear ? "MM-dd " : "yyyy-MM-dd ") + clock;
        return new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date(time));
    }

    private static final class State {
        final WeakReference<View> content;
        final WeakReference<View> avatar;
        final WeakReference<TextView> nativeTime;
        final Label label;
        final int originalMinimum;
        int appliedMinimum;
        String value;

        State(View row, View content, View avatar, TextView nativeTime) {
            this.content = new WeakReference<>(content);
            this.avatar = new WeakReference<>(avatar);
            this.nativeTime = new WeakReference<>(nativeTime);
            this.label = new Label(row, avatar);
            this.originalMinimum = row.getMinimumHeight();
            this.appliedMinimum = originalMinimum;
        }

        void reserveAndDraw(View row) {
            View a = avatar.get();
            if (a == null || !belongs(a, row) || a.getWidth() <= 0 || a.getHeight() <= 0) return;
            Rect rect = new Rect(0, 0, a.getWidth(), a.getHeight());
            if (!(row instanceof ViewGroup)) return;
            ((ViewGroup) row).offsetDescendantRectToMyCoords(a, rect);
            int needed = rect.bottom + label.space() + dp(row, 2);
            if (needed > row.getHeight()) {
                int minimum = Math.max(originalMinimum, needed);
                if (row.getMinimumHeight() < minimum) {
                    row.setMinimumHeight(minimum);
                    appliedMinimum = minimum;
                }
                return;
            }
            label.setBounds(0, 0, row.getWidth(), row.getHeight());
            label.invalidateSelf();
        }

        void restore(View row) {
            row.removeOnLayoutChangeListener(LAYOUT);
            row.getOverlay().remove(label);
            if (row.getMinimumHeight() == appliedMinimum && appliedMinimum != originalMinimum) {
                row.setMinimumHeight(originalMinimum);
            }
        }
    }

    private static int dp(View view, int value) {
        return Math.round(value * view.getResources().getDisplayMetrics().density);
    }

    private static final class Label extends Drawable {
        final WeakReference<View> row;
        final WeakReference<View> avatar;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Rect rect = new Rect();
        String value = "";
        int lineHeight;
        int gap;

        Label(View row, View avatar) {
            this.row = new WeakReference<>(row);
            this.avatar = new WeakReference<>(avatar);
            paint.setTextAlign(Paint.Align.CENTER);
        }

        void update(String text, int color) {
            View view = row.get();
            if (view == null) return;
            value = text;
            paint.setColor(color);
            paint.setTextSize(9f * view.getResources().getDisplayMetrics().scaledDensity);
            Paint.FontMetrics metrics = paint.getFontMetrics();
            lineHeight = (int) Math.ceil(metrics.descent - metrics.ascent);
            gap = dp(view, 2);
            invalidateSelf();
        }

        int space() { return gap + lineHeight; }

        @Override public void draw(Canvas canvas) {
            View r = row.get();
            View a = avatar.get();
            if (!(r instanceof ViewGroup) || a == null || !belongs(a, r)
                    || !a.isShown() || a.getWidth() <= 0 || a.getHeight() <= 0) return;
            rect.set(0, 0, a.getWidth(), a.getHeight());
            ((ViewGroup) r).offsetDescendantRectToMyCoords(a, rect);
            if (rect.left < 0 || rect.right > r.getWidth()
                    || rect.bottom + space() > r.getHeight()) return;
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(value, rect.exactCenterX(),
                    rect.bottom + gap - paint.getFontMetrics().ascent, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
