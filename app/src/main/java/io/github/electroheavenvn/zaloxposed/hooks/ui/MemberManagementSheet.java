package io.github.electroheavenvn.zaloxposed.hooks.ui;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import io.github.electroheavenvn.zaloxposed.utilities.LiquidGlassKit;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.MemberNotesStore;
import io.github.electroheavenvn.zaloxposed.utilities.MotionKit;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Liquid Glass Community & Group Member Management Sheet.
 *
 * Uses Zalo's REAL server-verified role metadata (Lp60/h0; -> Lz00/x2;) — never fake roles:
 * - Lists every group/community the user owns or administers (x2.J() owner / x2.C() admin).
 * - Shows member directory with search, role/note/muted filters, and real member display names.
 * - Real server-enforced actions gated by real permissions:
 *     * Owner (x2.J()): Promote / Demote Admin (Lbp/j0;->i)
 *     * Owner/Admin (x2.B()): Kick Member (Lrv/b;->r), Block Member (Lrv/b;->c)
 * - Clearly labeled client-side moderation tools:
 *     * Private 0600 Member Notes & Tags (MemberNotesStore)
 *     * Local Per-Member Mute/Hide (Zalo's server has no per-member mute API)
 */
@SuppressLint("SetTextI18n")
public final class MemberManagementSheet
{
    private MemberManagementSheet() {}

    public static final class GroupSummary
    {
        public final String groupId;
        public final String name;
        public final boolean isCommunity;
        public final boolean isOwner;
        public final boolean isAdmin;
        public final int memberCount;
        public final int pendingCount;
        public final String creatorId;
        public final Object rawGroupInfo;

        public GroupSummary(
            String groupId, String name, boolean isCommunity,
            boolean isOwner, boolean isAdmin, int memberCount,
            int pendingCount, String creatorId, Object rawGroupInfo)
        {
            this.groupId = groupId;
            this.name = name;
            this.isCommunity = isCommunity;
            this.isOwner = isOwner;
            this.isAdmin = isAdmin;
            this.memberCount = memberCount;
            this.pendingCount = pendingCount;
            this.creatorId = creatorId;
            this.rawGroupInfo = rawGroupInfo;
        }
    }

    public static final class MemberEntry
    {
        public final String uid;
        public final String displayName;
        public final boolean isOwner;
        public final boolean isAdmin;

        public MemberEntry(String uid, String displayName, boolean isOwner, boolean isAdmin)
        {
            this.uid = uid;
            this.displayName = displayName;
            this.isOwner = isOwner;
            this.isAdmin = isAdmin;
        }
    }

    // ==================== Real Zalo Group & Role Reflection ====================

    private static Class<?> loadFirstClass(ClassLoader cl, String... names)
    {
        if (cl == null) return null;
        for (String name : names)
        {
            try { return Class.forName(name, false, cl); }
            catch (ClassNotFoundException ignored) {}
        }
        return null;
    }

    public static List<GroupSummary> loadManagedGroups(ClassLoader cl)
    {
        List<GroupSummary> managed = new ArrayList<>();
        if (cl == null) return managed;
        try
        {
            // 26.11.02: p1c; 26.10.02: p60.h0
            Class<?> mgrCls = loadFirstClass(cl, "p1c", "p60.h0");
            if (mgrCls == null) return managed;
            Method listMethod = mgrCls.getDeclaredMethod("h");
            listMethod.setAccessible(true);
            Object rawList = listMethod.invoke(null);
            if (rawList instanceof List<?> items)
            {
                for (Object x2 : items)
                {
                    GroupSummary gs = parseGroupInfo(x2);
                    if (gs != null && (gs.isOwner || gs.isAdmin))
                        managed.add(gs);
                }
            }
        }
        catch (Throwable t)
        {
            Logger.e("loadManagedGroups failed", t);
        }
        return managed;
    }

    public static GroupSummary loadGroupById(ClassLoader cl, String groupId)
    {
        if (cl == null || groupId == null || groupId.trim().isEmpty()) return null;
        try
        {
            Class<?> mgrCls = loadFirstClass(cl, "p1c", "p60.h0");
            if (mgrCls == null) return null;
            Object x2 = null;
            for (String mn : new String[]{"e", "f"})
            {
                try
                {
                    Method m = mgrCls.getDeclaredMethod(mn, String.class);
                    m.setAccessible(true);
                    if (java.lang.reflect.Modifier.isStatic(m.getModifiers()))
                    {
                        x2 = m.invoke(null, groupId.trim());
                        if (x2 != null) break;
                    }
                }
                catch (Throwable ignored) {}
            }
            if (x2 == null)
            {
                Field instField = mgrCls.getDeclaredField("a");
                instField.setAccessible(true);
                Object inst = instField.get(null);
                if (inst != null)
                {
                    for (String mn : new String[]{"f", "e"})
                    {
                        try
                        {
                            Method m = mgrCls.getDeclaredMethod(mn, String.class);
                            if (!java.lang.reflect.Modifier.isStatic(m.getModifiers()))
                            {
                                m.setAccessible(true);
                                x2 = m.invoke(inst, groupId.trim());
                                if (x2 != null) break;
                            }
                        }
                        catch (Throwable ignored) {}
                    }
                }
            }
            return parseGroupInfo(x2);
        }
        catch (Throwable t)
        {
            Logger.e("loadGroupById failed", t);
            return null;
        }
    }

    private static boolean isV2611GroupInfo(Class<?> cls)
    {
        if ("qwb".equals(cls.getSimpleName())) return true;
        try { cls.getDeclaredMethod("L", String.class); return true; }
        catch (Throwable ignored) { return false; }
    }

    private static GroupSummary parseGroupInfo(Object x2)
    {
        if (x2 == null) return null;
        try
        {
            Class<?> cls = x2.getClass();
            String gid = readStringField(cls, x2, "a");
            if (gid.isEmpty()) return null;

            String name = readStringField(cls, x2, "b");
            if (name.isEmpty()) name = readStringField(cls, x2, "c");
            if (name.isEmpty()) name = "Nhóm #" + gid;

            String creatorId = readStringField(cls, x2, "h");
            int memberCount = readIntField(cls, x2, "i");
            int pendingCount = readIntField(cls, x2, "X");

            boolean v2611 = isV2611GroupInfo(cls);
            boolean isCommunity = invokeBoolMethod(cls, x2, v2611 ? "D" : "E");
            boolean isOwner = invokeBoolMethod(cls, x2, v2611 ? "K" : "J");
            boolean isAdmin = invokeBoolMethod(cls, x2, v2611 ? "B" : "C");

            return new GroupSummary(gid, name, isCommunity, isOwner, isAdmin,
                memberCount, pendingCount, creatorId, x2);
        }
        catch (Throwable ignored)
        {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public static List<MemberEntry> loadGroupMembers(ClassLoader cl, GroupSummary group)
    {
        List<MemberEntry> entries = new ArrayList<>();
        if (group == null || group.rawGroupInfo == null) return entries;
        Set<String> uids = new LinkedHashSet<>();

        try
        {
            Object x2 = group.rawGroupInfo;
            Class<?> cls = x2.getClass();

            if (!group.creatorId.isEmpty()) uids.add(group.creatorId);

            // Admin UIDs from GroupMgr map (p1c.b in 26.11.02, p60.h0.c in 26.10.02)
            if (cl != null)
            {
                try
                {
                    Class<?> mgrCls = loadFirstClass(cl, "p1c", "p60.h0");
                    if (mgrCls != null)
                    {
                        for (String fn : new String[]{"b", "c"})
                        {
                            try
                            {
                                Field mapField = mgrCls.getDeclaredField(fn);
                                mapField.setAccessible(true);
                                Object mapObj = mapField.get(null);
                                if (mapObj instanceof Map<?, ?> adminMap)
                                {
                                    Object adminList = adminMap.get(group.groupId);
                                    if (adminList instanceof List<?> list)
                                    {
                                        for (Object o : list)
                                            if (o != null && !o.toString().isEmpty()) uids.add(o.toString());
                                    }
                                    break;
                                }
                            }
                            catch (Throwable ignored) {}
                        }
                    }
                }
                catch (Throwable ignored) {}
            }

            // Member UIDs from x2.G / Q (26.11.02) / P (26.10.02)
            for (String fieldName : new String[]{"G", "Q", "P"})
            {
                try
                {
                    Field f = cls.getDeclaredField(fieldName);
                    f.setAccessible(true);
                    Object val = f.get(x2);
                    if (val instanceof List<?> list)
                    {
                        for (Object o : list)
                        {
                            if (o == null) continue;
                            String uid = extractUidFromObject(o);
                            if (!uid.isEmpty()) uids.add(uid);
                        }
                    }
                }
                catch (Throwable ignored) {}
            }

            // Also include any locally annotated/muted UIDs for this group
            uids.addAll(MemberNotesStore.getAnnotatedUids(group.groupId));

            boolean v2611 = isV2611GroupInfo(cls);
            Method isOwnerUid = null;
            Method isAdminUid = null;
            try { isOwnerUid = cls.getDeclaredMethod(v2611 ? "L" : "K", String.class); isOwnerUid.setAccessible(true); } catch (Throwable ignored) {}
            try { isAdminUid = cls.getDeclaredMethod(v2611 ? "C" : "D", String.class); isAdminUid.setAccessible(true); } catch (Throwable ignored) {}

            for (String uid : uids)
            {
                boolean owner = uid.equals(group.creatorId);
                if (!owner && isOwnerUid != null)
                {
                    try { owner = Boolean.TRUE.equals(isOwnerUid.invoke(x2, uid)); } catch (Throwable ignored) {}
                }
                boolean admin = false;
                if (isAdminUid != null)
                {
                    try { admin = Boolean.TRUE.equals(isAdminUid.invoke(x2, uid)); } catch (Throwable ignored) {}
                }
                String displayName = resolveContactName(cl, uid);
                entries.add(new MemberEntry(uid, displayName, owner, admin));
            }
        }
        catch (Throwable t)
        {
            Logger.e("loadGroupMembers failed", t);
        }

        // Sort: Owner first, then Admins, then Members alphabetically
        Collections.sort(entries, (a, b) ->
        {
            if (a.isOwner != b.isOwner) return a.isOwner ? -1 : 1;
            if (a.isAdmin != b.isAdmin) return a.isAdmin ? -1 : 1;
            return a.displayName.compareToIgnoreCase(b.displayName);
        });
        return entries;
    }

    private static String extractUidFromObject(Object o)
    {
        if (o instanceof String s) return s.trim();
        if (o instanceof Number n) return String.valueOf(n.longValue());
        try
        {
            for (String fn : new String[]{"uid", "id", "a", "userId"})
            {
                try
                {
                    Field f = o.getClass().getDeclaredField(fn);
                    f.setAccessible(true);
                    Object v = f.get(o);
                    if (v instanceof String s && !s.trim().isEmpty()) return s.trim();
                }
                catch (Throwable ignored) {}
            }
        }
        catch (Throwable ignored) {}
        return "";
    }

    private static String resolveContactName(ClassLoader cl, String uid)
    {
        if (cl != null && uid != null && !uid.isEmpty())
        {
            // 26.11.02: u0k.g(uid, false) -> ContactProfile; 26.10.02: p60.h0 -> ContactProfile
            try
            {
                Object cp = null;
                Class<?> u0kCls = loadFirstClass(cl, "u0k");
                if (u0kCls != null)
                {
                    try
                    {
                        Method g = u0kCls.getDeclaredMethod("g", String.class, boolean.class);
                        g.setAccessible(true);
                        cp = g.invoke(null, uid, false);
                    }
                    catch (Throwable ignored) {}
                }
                if (cp == null)
                {
                    Class<?> mgrCls = loadFirstClass(cl, "p1c", "p60.h0");
                    if (mgrCls != null)
                    {
                        for (Method m : mgrCls.getDeclaredMethods())
                        {
                            if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == String.class
                                && m.getReturnType().getName().endsWith("ContactProfile"))
                            {
                                m.setAccessible(true);
                                cp = m.invoke(null, uid);
                                break;
                            }
                        }
                    }
                }
                if (cp != null)
                {
                    for (String fn : new String[]{"s", "r", "displayName", "A1", "D1"})
                    {
                        try
                        {
                            Field f = cp.getClass().getDeclaredField(fn);
                            f.setAccessible(true);
                            Object val = f.get(cp);
                            if (val instanceof String s && !s.trim().isEmpty() && !s.equals(uid))
                                return s.trim();
                        }
                        catch (Throwable ignored) {}
                    }
                }
            }
            catch (Throwable ignored) {}
        }
        return "UID " + uid;
    }

    // ==================== Real Server Admin Actions ====================

    private static boolean executeSetAdmin(ClassLoader cl, String groupId, String uid, boolean promote)
    {
        try
        {
            // 26.11.02: g1v.i; 26.10.02: bp.j0.i
            Class<?> j0Cls = loadFirstClass(cl, "g1v", "bp.j0");
            if (j0Cls == null) return false;
            Object j0 = j0Cls.getDeclaredConstructor().newInstance();
            Method iMethod = j0Cls.getDeclaredMethod("i", String.class, ArrayList.class, boolean.class);
            iMethod.setAccessible(true);
            ArrayList<String> list = new ArrayList<>();
            list.add(uid);
            iMethod.invoke(j0, groupId, list, promote);
            return true;
        }
        catch (Throwable t)
        {
            Logger.e("executeSetAdmin failed", t);
            return false;
        }
    }

    private static boolean executeKickMember(ClassLoader cl, String groupId, String uid)
    {
        try
        {
            long gidLong = Long.parseLong(groupId.trim());
            long uidLong = Long.parseLong(uid.trim());
            // 26.11.02: u6x.H; 26.10.02: rv.b.r
            Class<?> rvbCls = io.github.electroheavenvn.zaloxposed.utilities.ZaloResolver.resolveGroupRepoClass(cl);
            if (rvbCls == null) return false;
            Object inst = null;
            try
            {
                Field instField = rvbCls.getDeclaredField("a");
                instField.setAccessible(true);
                inst = instField.get(null);
            }
            catch (Throwable ignored) {}

            for (Method m : rvbCls.getDeclaredMethods())
            {
                if (!("H".equals(m.getName()) || "r".equals(m.getName()))) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length != 3 || !List.class.isAssignableFrom(pt[1])) continue;
                boolean isStatic = java.lang.reflect.Modifier.isStatic(m.getModifiers());
                Object target = isStatic ? null : inst;
                if (!isStatic && target == null) continue;

                if (pt[0] == long.class)
                {
                    m.setAccessible(true);
                    Object cont = createNoopContinuation(cl, pt[2]);
                    m.invoke(target, gidLong, Collections.singletonList(uidLong), cont);
                    return true;
                }
                if (pt[0] == int.class
                    && gidLong >= Integer.MIN_VALUE && gidLong <= Integer.MAX_VALUE
                    && uidLong >= Integer.MIN_VALUE && uidLong <= Integer.MAX_VALUE)
                {
                    m.setAccessible(true);
                    Object cont = createNoopContinuation(cl, pt[2]);
                    m.invoke(target, (int) gidLong, Collections.singletonList((int) uidLong), cont);
                    return true;
                }
            }
        }
        catch (Throwable t)
        {
            Logger.e("executeKickMember failed", t);
        }
        return false;
    }

    private static boolean executeBlockMember(ClassLoader cl, String groupId, String uid, boolean block)
    {
        try
        {
            // 26.11.02: u6x.i; 26.10.02: rv.b.c
            Class<?> rvbCls = io.github.electroheavenvn.zaloxposed.utilities.ZaloResolver.resolveGroupRepoClass(cl);
            if (rvbCls == null) return false;
            Object inst = null;
            try
            {
                Field instField = rvbCls.getDeclaredField("a");
                instField.setAccessible(true);
                inst = instField.get(null);
            }
            catch (Throwable ignored) {}

            for (Method m : rvbCls.getDeclaredMethods())
            {
                if (("i".equals(m.getName()) || "c".equals(m.getName()))
                    && m.getParameterCount() == 4
                    && m.getParameterTypes()[0] == String.class
                    && ArrayList.class.isAssignableFrom(m.getParameterTypes()[1])
                    && m.getParameterTypes()[2] == boolean.class)
                {
                    boolean isStatic = java.lang.reflect.Modifier.isStatic(m.getModifiers());
                    Object target = isStatic ? null : inst;
                    if (!isStatic && target == null) continue;

                    m.setAccessible(true);
                    Object cont = createNoopContinuation(cl, m.getParameterTypes()[3]);
                    ArrayList<String> list = new ArrayList<>();
                    list.add(uid);
                    m.invoke(target, groupId, list, block, cont);
                    return true;
                }
            }
        }
        catch (Throwable t)
        {
            Logger.e("executeBlockMember failed", t);
        }
        return false;
    }

    private static Object createNoopContinuation(ClassLoader cl, Class<?> contType)
    {
        try
        {
            if (contType.isInterface())
            {
                return Proxy.newProxyInstance(cl, new Class<?>[]{contType}, (proxy, method, args) ->
                {
                    if (method.getDeclaringClass() == Object.class)
                    {
                        String mName = method.getName();
                        if ("equals".equals(mName)) return args != null && args.length == 1 && proxy == args[0];
                        if ("hashCode".equals(mName)) return System.identityHashCode(proxy);
                        if ("toString".equals(mName)) return "NoopContinuation@" + Integer.toHexString(System.identityHashCode(proxy));
                    }
                    if ("getContext".equals(method.getName()))
                    {
                        for (String[] pair : new String[][]{
                            {"kotlin.coroutines.EmptyCoroutineContext", "INSTANCE"},
                            {"nl8", "a"}
                        })
                        {
                            try
                            {
                                Class<?> emptyCtx = Class.forName(pair[0], false, cl);
                                Field inst = emptyCtx.getDeclaredField(pair[1]);
                                inst.setAccessible(true);
                                return inst.get(null);
                            }
                            catch (Throwable ignored) {}
                        }
                    }
                    return null;
                });
            }
        }
        catch (Throwable ignored) {}
        return null;
    }

    // ==================== UI Entry 1: Managed Groups / Communities Picker ====================

    public static void showGroupPicker(Context context, ClassLoader cl)
    {
        if (context == null) return;
        boolean en = Utils.IsEnglish();
        List<GroupSummary> groups = loadManagedGroups(cl);

        // If user is currently inside a managed group, jump straight to it or show picker with it first
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(context, 20);

        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = LiquidGlassKit.dpInt(context, 16);
        root.setPadding(padH, LiquidGlassKit.dpInt(context, 10), padH, LiquidGlassKit.dpInt(context, 16));
        root.setMinimumWidth(sheetWidth);
        root.setBackground(LiquidGlassKit.createSheetSurface(context, 28f));

        Runnable dismissSheet = () ->
            MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

        addSheetHeader(context, root,
            en ? "Community & Group Manager" : "Quản lý Nhóm & Cộng đồng",
            en ? "Real owner/admin permissions verified by Zalo"
               : "Chỉ hiển thị nhóm/cộng đồng bạn có quyền Trưởng/Phó nhóm thật",
            dismissSheet);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            Math.min(LiquidGlassKit.dpInt(context, 420), (int) (dm.heightPixels * 0.60f))));

        LinearLayout listLayout = new LinearLayout(context);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listLayout);
        root.addView(scroll);

        if (groups.isEmpty())
        {
            TextView emptyTv = new TextView(context);
            emptyTv.setText(en
                ? "No groups or communities found where you hold Owner or Admin permissions yet.\nOpen any group you manage to load it into Zalo's cache, then reopen this manager."
                : "Chưa tìm thấy nhóm hoặc cộng đồng nào bạn là Trưởng/Phó nhóm.\nHãy mở một nhóm bạn đang quản lý trong Zalo rồi mở lại bảng này.");
            emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            emptyTv.setTextColor(LiquidGlassKit.textSecondary(context));
            emptyTv.setLineSpacing(LiquidGlassKit.dp(context, 3f), 1f);
            emptyTv.setPadding(
                LiquidGlassKit.dpInt(context, 14), LiquidGlassKit.dpInt(context, 16),
                LiquidGlassKit.dpInt(context, 14), LiquidGlassKit.dpInt(context, 16));
            emptyTv.setBackground(LiquidGlassKit.createCardSurface(context, 16f, false));
            listLayout.addView(emptyTv);
        }
        else
        {
            for (GroupSummary g : groups)
            {
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(
                    LiquidGlassKit.dpInt(context, 14), LiquidGlassKit.dpInt(context, 12),
                    LiquidGlassKit.dpInt(context, 14), LiquidGlassKit.dpInt(context, 12));
                row.setBackground(LiquidGlassKit.createCardSurface(context, 16f, false));
                row.setClickable(true);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.bottomMargin = LiquidGlassKit.dpInt(context, 8);
                row.setLayoutParams(rLp);
                MotionKit.attachLiquidPress(row, 0.96f, true);

                LinearLayout info = new LinearLayout(context);
                info.setOrientation(LinearLayout.VERTICAL);
                info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView nameTv = new TextView(context);
                nameTv.setText(g.name);
                nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.8f);
                nameTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                nameTv.setTextColor(LiquidGlassKit.textPrimary(context));
                info.addView(nameTv);

                String roleLabel = g.isOwner
                    ? (en ? "Owner" : "Trưởng nhóm")
                    : (en ? "Admin" : "Phó nhóm");
                String typeLabel = g.isCommunity
                    ? (en ? "Community" : "Cộng đồng")
                    : (en ? "Group" : "Nhóm");
                String pendingStr = g.pendingCount > 0
                    ? (" · " + g.pendingCount + (en ? " pending" : " chờ duyệt"))
                    : "";
                TextView metaTv = new TextView(context);
                metaTv.setText(typeLabel + " · " + roleLabel + " · " + g.memberCount + (en ? " members" : " TV") + pendingStr);
                metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                metaTv.setTextColor(g.isOwner ? LiquidGlassKit.accent(context) : LiquidGlassKit.textSecondary(context));
                metaTv.setPadding(0, LiquidGlassKit.dpInt(context, 2), 0, 0);
                info.addView(metaTv);

                row.addView(info);

                TextView openBtn = new TextView(context);
                openBtn.setText(en ? "Manage" : "Quản lý");
                openBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
                openBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                openBtn.setTextColor(LiquidGlassKit.accent(context));
                openBtn.setPadding(
                    LiquidGlassKit.dpInt(context, 11), LiquidGlassKit.dpInt(context, 6),
                    LiquidGlassKit.dpInt(context, 11), LiquidGlassKit.dpInt(context, 6));
                openBtn.setBackground(LiquidGlassKit.createPillSurface(context, true));
                row.addView(openBtn);

                row.setOnClickListener(v ->
                {
                    dismissSheet.run();
                    showForGroup(context, cl, g);
                });
                listLayout.addView(row);
            }
        }

        dialog.setCanceledOnTouchOutside(true);
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
    }

    // ==================== UI Entry 2: Member Directory & Moderation Sheet ====================

    public static void showForGroup(Context context, ClassLoader cl, GroupSummary group)
    {
        if (context == null || group == null) return;
        boolean en = Utils.IsEnglish();
        List<MemberEntry> allMembers = loadGroupMembers(cl, group);

        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int sheetWidth = dm.widthPixels - LiquidGlassKit.dpInt(context, 20);

        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = LiquidGlassKit.dpInt(context, 16);
        root.setPadding(padH, LiquidGlassKit.dpInt(context, 10), padH, LiquidGlassKit.dpInt(context, 16));
        root.setMinimumWidth(sheetWidth);
        root.setBackground(LiquidGlassKit.createSheetSurface(context, 28f));

        Runnable dismissSheet = () ->
            MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

        String roleBadge = group.isOwner
            ? (en ? "Owner" : "Trưởng nhóm")
            : (group.isAdmin ? (en ? "Admin" : "Phó nhóm") : (en ? "Member" : "Thành viên"));
        addSheetHeader(context, root,
            group.name,
            (group.isCommunity ? (en ? "Community" : "Cộng đồng") : (en ? "Group" : "Nhóm"))
                + " · " + roleBadge + " · " + Math.max(group.memberCount, allMembers.size())
                + (en ? " members" : " thành viên")
                + (group.pendingCount > 0 ? (" · " + group.pendingCount + (en ? " pending" : " chờ duyệt")) : ""),
            dismissSheet);

        // Search box
        EditText searchEt = new EditText(context);
        searchEt.setHint(en ? "Search member name, UID or note..." : "Tìm theo tên, UID hoặc ghi chú...");
        searchEt.setHintTextColor(LiquidGlassKit.textTertiary(context));
        searchEt.setTextColor(LiquidGlassKit.textPrimary(context));
        searchEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f);
        searchEt.setSingleLine(true);
        searchEt.setInputType(InputType.TYPE_CLASS_TEXT);
        searchEt.setBackground(LiquidGlassKit.createInputSurface(context, 13f));
        searchEt.setPadding(
            LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 9),
            LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 9));
        root.addView(searchEt);

        // Filter pills: All / Admins / Annotated / Locally Muted
        final int[] activeFilter = {0};
        final String[] filterLabels = {
            en ? "All" : "Tất cả",
            en ? "Admins" : "Quản trị",
            en ? "Notes" : "Ghi chú",
            en ? "Local Mute" : "Tắt tiếng cục bộ"
        };

        HorizontalScrollView filterScroll = new HorizontalScrollView(context);
        filterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = LiquidGlassKit.dpInt(context, 8);
        fLp.bottomMargin = LiquidGlassKit.dpInt(context, 8);
        filterScroll.setLayoutParams(fLp);

        LinearLayout filterRow = new LinearLayout(context);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterScroll.addView(filterRow);
        root.addView(filterScroll);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            Math.min(LiquidGlassKit.dpInt(context, 380), (int) (dm.heightPixels * 0.52f))));

        LinearLayout memberList = new LinearLayout(context);
        memberList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(memberList);
        root.addView(scroll);

        final Runnable[] renderRef = new Runnable[1];
        renderRef[0] = () ->
        {
            memberList.removeAllViews();
            String query = searchEt.getText() != null ? searchEt.getText().toString() : "";
            int shown = 0;

            for (MemberEntry m : allMembers)
            {
                String note = MemberNotesStore.getNote(group.groupId, m.uid);
                String tag = MemberNotesStore.getTag(group.groupId, m.uid);
                boolean muted = MemberNotesStore.isLocallyMuted(group.groupId, m.uid);

                if (activeFilter[0] == 1 && !m.isOwner && !m.isAdmin) continue;
                if (activeFilter[0] == 2 && note.isEmpty() && tag.isEmpty()) continue;
                if (activeFilter[0] == 3 && !muted) continue;

                String searchable = m.displayName + " " + m.uid + " " + note + " " + tag;
                if (!MemberNotesStore.matchesQuery(searchable, query)) continue;

                shown++;
                memberList.addView(buildMemberCard(context, cl, group, m, note, tag, muted, renderRef[0]));
            }

            if (shown == 0)
            {
                TextView none = new TextView(context);
                none.setText(en ? "No matching members." : "Không có thành viên phù hợp.");
                none.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                none.setTextColor(LiquidGlassKit.textSecondary(context));
                none.setGravity(Gravity.CENTER);
                none.setPadding(0, LiquidGlassKit.dpInt(context, 24), 0, LiquidGlassKit.dpInt(context, 24));
                memberList.addView(none);
            }
        };

        final TextView[] pills = new TextView[filterLabels.length];
        for (int i = 0; i < filterLabels.length; i++)
        {
            final int idx = i;
            TextView pill = new TextView(context);
            pill.setText(filterLabels[i]);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
            pill.setTypeface(Typeface.create("sans-serif-medium", i == 0 ? Typeface.BOLD : Typeface.NORMAL));
            pill.setTextColor(i == 0 ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
            pill.setPadding(
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 6),
                LiquidGlassKit.dpInt(context, 12), LiquidGlassKit.dpInt(context, 6));
            pill.setBackground(LiquidGlassKit.createPillSurface(context, i == 0));
            pill.setClickable(true);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.rightMargin = LiquidGlassKit.dpInt(context, 6);
            pill.setLayoutParams(pLp);
            MotionKit.attachLiquidPress(pill, 0.90f, true);
            pill.setOnClickListener(v ->
            {
                activeFilter[0] = idx;
                for (int j = 0; j < pills.length; j++)
                {
                    boolean sel = (j == idx);
                    pills[j].setBackground(LiquidGlassKit.createPillSurface(context, sel));
                    pills[j].setTextColor(sel ? LiquidGlassKit.accent(context) : LiquidGlassKit.textPrimary(context));
                    pills[j].setTypeface(Typeface.create("sans-serif-medium", sel ? Typeface.BOLD : Typeface.NORMAL));
                }
                renderRef[0].run();
            });
            pills[i] = pill;
            filterRow.addView(pill);
        }

        final android.os.Handler searchHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        searchEt.addTextChangedListener(new TextWatcher()
        {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c)
            {
                searchHandler.removeCallbacks(renderRef[0]);
                searchHandler.postDelayed(renderRef[0], 120L);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        dialog.setOnDismissListener(d -> searchHandler.removeCallbacksAndMessages(null));

        renderRef[0].run();

        dialog.setCanceledOnTouchOutside(true);
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
    }

    private static View buildMemberCard(
        Context ctx, ClassLoader cl, GroupSummary group, MemberEntry member,
        String note, String tag, boolean muted, Runnable refreshList)
    {
        boolean en = Utils.IsEnglish();
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 10),
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 10));
        card.setBackground(LiquidGlassKit.createCardSurface(ctx, 15f, false));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.bottomMargin = LiquidGlassKit.dpInt(ctx, 8);
        card.setLayoutParams(cLp);

        LinearLayout topRow = new LinearLayout(ctx);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView nameTv = new TextView(ctx);
        nameTv.setText(member.displayName);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        nameTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        nameTv.setTextColor(LiquidGlassKit.textPrimary(ctx));
        nameTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topRow.addView(nameTv);

        String roleText = member.isOwner
            ? (en ? "Owner" : "Trưởng nhóm")
            : (member.isAdmin ? (en ? "Admin" : "Phó nhóm") : (en ? "Member" : "Thành viên"));
        TextView badge = new TextView(ctx);
        badge.setText(roleText);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        badge.setTextColor(member.isOwner || member.isAdmin ? LiquidGlassKit.accent(ctx) : LiquidGlassKit.textSecondary(ctx));
        badge.setPadding(
            LiquidGlassKit.dpInt(ctx, 8), LiquidGlassKit.dpInt(ctx, 3),
            LiquidGlassKit.dpInt(ctx, 8), LiquidGlassKit.dpInt(ctx, 3));
        badge.setBackground(LiquidGlassKit.createPillSurface(ctx, member.isOwner || member.isAdmin));
        topRow.addView(badge);
        card.addView(topRow);

        StringBuilder sub = new StringBuilder("UID: ").append(member.uid);
        if (!tag.isEmpty()) sub.append(" · [").append(tag).append("]");
        if (muted) sub.append(en ? " · Locally muted" : " · Đã tắt tiếng cục bộ");
        if (!note.isEmpty()) sub.append("\n").append(note);

        TextView subTv = new TextView(ctx);
        subTv.setText(sub.toString());
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        subTv.setTextColor(LiquidGlassKit.textSecondary(ctx));
        subTv.setPadding(0, LiquidGlassKit.dpInt(ctx, 3), 0, LiquidGlassKit.dpInt(ctx, 8));
        card.addView(subTv);

        // Action Buttons Row (horizontal scroll so every button stays crisp and readable)
        HorizontalScrollView actScroll = new HorizontalScrollView(ctx);
        actScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout actRow = new LinearLayout(ctx);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        actScroll.addView(actRow);

        // 1. Note / Tag button (local 0600)
        actRow.addView(makeActionChip(ctx,
            note.isEmpty() ? (en ? "Note" : "Ghi chú") : (en ? "Edit Note" : "Sửa ghi chú"),
            false, false,
            v -> showNoteEditorDialog(ctx, group.groupId, member, refreshList)));

        // 2. Local Mute toggle (clearly labeled client-side)
        actRow.addView(makeActionChip(ctx,
            muted ? (en ? "Unmute (Local)" : "Bỏ ẩn (Cục bộ)") : (en ? "Mute (Local)" : "Ẩn tin (Cục bộ)"),
            muted, false,
            v ->
            {
                MemberNotesStore.setLocallyMuted(group.groupId, member.uid, !muted);
                Toast.makeText(ctx, !muted
                    ? (en ? "Locally muted messages from " + member.displayName : "Đã ẩn tin cục bộ của " + member.displayName)
                    : (en ? "Unmuted " + member.displayName : "Đã hiện lại tin của " + member.displayName),
                    Toast.LENGTH_SHORT).show();
                refreshList.run();
            }));

        // 3. Real Owner-only Promote / Demote Admin
        if (group.isOwner && !member.isOwner)
        {
            final boolean nextAdmin = !member.isAdmin;
            actRow.addView(makeActionChip(ctx,
                nextAdmin ? (en ? "Make Admin" : "Bổ nhiệm Phó") : (en ? "Remove Admin" : "Gỡ Phó nhóm"),
                true, false,
                v -> new Thread(() ->
                {
                    boolean ok = executeSetAdmin(cl, group.groupId, member.uid, nextAdmin);
                    new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(ctx, ok
                        ? (nextAdmin ? (en ? "Admin request sent" : "Đã gửi yêu cầu cấp Phó nhóm")
                                     : (en ? "Demote request sent" : "Đã gửi yêu cầu gỡ Phó nhóm"))
                        : (en ? "Action failed" : "Thao tác thất bại"), Toast.LENGTH_SHORT).show());
                }, "zxp-grp-admin").start()));
        }

        // 4. Real Owner/Admin Kick & Block (cannot kick owner or fellow admin unless owner)
        boolean canModerate = !member.isOwner && (group.isOwner || (group.isAdmin && !member.isAdmin));
        if (canModerate)
        {
            actRow.addView(makeActionChip(ctx,
                en ? "Kick" : "Xoá khỏi nhóm",
                false, true,
                v -> confirmAction(ctx,
                    en ? "Remove " + member.displayName + " from group?" : "Xoá " + member.displayName + " khỏi nhóm?",
                    () -> new Thread(() ->
                    {
                        boolean ok = executeKickMember(cl, group.groupId, member.uid);
                        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(ctx, ok
                            ? (en ? "Kick request sent" : "Đã gửi yêu cầu xoá thành viên")
                            : (en ? "Kick failed" : "Không thể xoá thành viên"), Toast.LENGTH_SHORT).show());
                    }, "zxp-grp-kick").start())));

            actRow.addView(makeActionChip(ctx,
                en ? "Block" : "Chặn",
                false, true,
                v -> confirmAction(ctx,
                    en ? "Block " + member.displayName + " from rejoining?" : "Chặn " + member.displayName + " tham gia lại nhóm?",
                    () -> new Thread(() ->
                    {
                        boolean ok = executeBlockMember(cl, group.groupId, member.uid, true);
                        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(ctx, ok
                            ? (en ? "Block request sent" : "Đã gửi yêu cầu chặn thành viên")
                            : (en ? "Block failed" : "Không thể chặn thành viên"), Toast.LENGTH_SHORT).show());
                    }, "zxp-grp-block").start())));
        }

        card.addView(actScroll);
        return card;
    }

    private static TextView makeActionChip(
        Context ctx, String label, boolean highlighted, boolean destructive, View.OnClickListener onClick)
    {
        TextView btn = new TextView(ctx);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        btn.setTypeface(Typeface.create("sans-serif-medium", highlighted || destructive ? Typeface.BOLD : Typeface.NORMAL));
        btn.setTextColor(destructive ? LiquidGlassKit.destructive(ctx)
            : (highlighted ? LiquidGlassKit.accent(ctx) : LiquidGlassKit.textPrimary(ctx)));
        btn.setPadding(
            LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 6),
            LiquidGlassKit.dpInt(ctx, 10), LiquidGlassKit.dpInt(ctx, 6));
        btn.setBackground(LiquidGlassKit.createPillSurface(ctx, highlighted));
        btn.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
        btn.setLayoutParams(lp);
        MotionKit.attachLiquidPress(btn, 0.90f, true);
        btn.setOnClickListener(onClick);
        return btn;
    }

    private static void showNoteEditorDialog(Context ctx, String groupId, MemberEntry member, Runnable onSaved)
    {
        boolean en = Utils.IsEnglish();
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = LiquidGlassKit.dpInt(ctx, 16);
        root.setPadding(padH, LiquidGlassKit.dpInt(ctx, 12), padH, LiquidGlassKit.dpInt(ctx, 16));
        root.setMinimumWidth(dm.widthPixels - LiquidGlassKit.dpInt(ctx, 20));
        root.setBackground(LiquidGlassKit.createSheetSurface(ctx, 26f));

        Runnable dismiss = () -> MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);
        addSheetHeader(ctx, root,
            (en ? "Note: " : "Ghi chú: ") + member.displayName,
            "UID " + member.uid + (en ? " · Saved privately (0600)" : " · Lưu riêng tư trên máy"),
            dismiss);

        EditText tagEt = new EditText(ctx);
        tagEt.setHint(en ? "Tag (e.g. VIP, Warning, Mod)" : "Nhãn (vd: VIP, Cảnh báo, Mod)");
        tagEt.setText(MemberNotesStore.getTag(groupId, member.uid));
        tagEt.setHintTextColor(LiquidGlassKit.textTertiary(ctx));
        tagEt.setTextColor(LiquidGlassKit.textPrimary(ctx));
        tagEt.setSingleLine(true);
        tagEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tagEt.setPadding(
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 10),
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 10));
        tagEt.setBackground(LiquidGlassKit.createInputSurface(ctx, 12f));
        root.addView(tagEt);

        EditText noteEt = new EditText(ctx);
        noteEt.setHint(en ? "Moderator note..." : "Nội dung ghi chú thành viên...");
        noteEt.setText(MemberNotesStore.getNote(groupId, member.uid));
        noteEt.setHintTextColor(LiquidGlassKit.textTertiary(ctx));
        noteEt.setTextColor(LiquidGlassKit.textPrimary(ctx));
        noteEt.setMinLines(2);
        noteEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        noteEt.setPadding(
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 10),
            LiquidGlassKit.dpInt(ctx, 12), LiquidGlassKit.dpInt(ctx, 10));
        noteEt.setBackground(LiquidGlassKit.createInputSurface(ctx, 12f));
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nLp.topMargin = LiquidGlassKit.dpInt(ctx, 8);
        noteEt.setLayoutParams(nLp);
        root.addView(noteEt);

        TextView saveBtn = new TextView(ctx);
        saveBtn.setText(en ? "Save Note" : "Lưu ghi chú");
        saveBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        saveBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        saveBtn.setTextColor(Color.WHITE);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setClickable(true);
        saveBtn.setBackground(LiquidGlassKit.createAccentPill(ctx, 14f));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, LiquidGlassKit.dpInt(ctx, 44));
        sLp.topMargin = LiquidGlassKit.dpInt(ctx, 12);
        saveBtn.setLayoutParams(sLp);
        MotionKit.attachLiquidPress(saveBtn, 0.95f, true);
        saveBtn.setOnClickListener(v ->
        {
            MemberNotesStore.setTag(groupId, member.uid, tagEt.getText() != null ? tagEt.getText().toString() : "");
            MemberNotesStore.setNote(groupId, member.uid, noteEt.getText() != null ? noteEt.getText().toString() : "");
            dismiss.run();
            if (onSaved != null) onSaved.run();
        });
        root.addView(saveBtn);

        dialog.setCanceledOnTouchOutside(true);
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
    }

    private static void confirmAction(Context ctx, String message, Runnable onConfirm)
    {
        boolean en = Utils.IsEnglish();
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = LiquidGlassKit.dpInt(ctx, 18);
        root.setPadding(padH, LiquidGlassKit.dpInt(ctx, 16), padH, LiquidGlassKit.dpInt(ctx, 16));
        root.setMinimumWidth(dm.widthPixels - LiquidGlassKit.dpInt(ctx, 32));
        root.setBackground(LiquidGlassKit.createSheetSurface(ctx, 24f));

        Runnable dismiss = () -> MotionKit.animateSheetDismiss(dialog, root, LiquidGlassKit.DEFAULT_SHEET_BLUR_RADIUS);

        TextView msgTv = new TextView(ctx);
        msgTv.setText(message);
        msgTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        msgTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        msgTv.setTextColor(LiquidGlassKit.textPrimary(ctx));
        msgTv.setPadding(0, 0, 0, LiquidGlassKit.dpInt(ctx, 14));
        root.addView(msgTv);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);

        TextView cancel = new TextView(ctx);
        cancel.setText(en ? "Cancel" : "Huỷ");
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        cancel.setTextColor(LiquidGlassKit.textSecondary(ctx));
        cancel.setGravity(Gravity.CENTER);
        cancel.setClickable(true);
        cancel.setBackground(LiquidGlassKit.createCardSurface(ctx, 14f, false));
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(ctx, 42), 1f);
        lp1.rightMargin = LiquidGlassKit.dpInt(ctx, 6);
        cancel.setLayoutParams(lp1);
        MotionKit.attachLiquidPress(cancel, 0.94f, true);
        cancel.setOnClickListener(v -> dismiss.run());
        row.addView(cancel);

        TextView ok = new TextView(ctx);
        ok.setText(en ? "Confirm" : "Xác nhận");
        ok.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        ok.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        ok.setTextColor(LiquidGlassKit.destructive(ctx));
        ok.setGravity(Gravity.CENTER);
        ok.setClickable(true);
        ok.setBackground(LiquidGlassKit.createCardSurface(ctx, 14f, false));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LiquidGlassKit.dpInt(ctx, 42), 1f);
        lp2.leftMargin = LiquidGlassKit.dpInt(ctx, 6);
        ok.setLayoutParams(lp2);
        MotionKit.attachLiquidPress(ok, 0.94f, true);
        ok.setOnClickListener(v ->
        {
            dismiss.run();
            if (onConfirm != null) onConfirm.run();
        });
        row.addView(ok);
        root.addView(row);

        dialog.setCanceledOnTouchOutside(true);
        LiquidGlassKit.showFloatingGlassSheetSafely(dialog, root);
    }

    private static void addSheetHeader(
        Context ctx, LinearLayout root, String title, String subtitle, Runnable dismissSheet)
    {
        View handle = new View(ctx);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
            LiquidGlassKit.dpInt(ctx, 38), LiquidGlassKit.dpInt(ctx, 4));
        hLp.gravity = Gravity.CENTER_HORIZONTAL;
        hLp.bottomMargin = LiquidGlassKit.dpInt(ctx, 10);
        handle.setLayoutParams(hLp);
        GradientDrawable hBg = new GradientDrawable();
        hBg.setCornerRadius(LiquidGlassKit.dp(ctx, 10));
        hBg.setColor(LiquidGlassKit.handleColor(ctx));
        handle.setBackground(hBg);
        root.addView(handle);

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(LiquidGlassKit.dpInt(ctx, 2), 0, 0, LiquidGlassKit.dpInt(ctx, 10));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setTextColor(LiquidGlassKit.textPrimary(ctx));
        col.addView(t);

        if (subtitle != null && !subtitle.isEmpty())
        {
            TextView s = new TextView(ctx);
            s.setText(subtitle);
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
            s.setTextColor(LiquidGlassKit.textSecondary(ctx));
            s.setPadding(0, LiquidGlassKit.dpInt(ctx, 2), 0, 0);
            col.addView(s);
        }
        header.addView(col);

        TextView closeBtn = new TextView(ctx);
        closeBtn.setText("✕");
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
        closeBtn.setTextColor(LiquidGlassKit.textSecondary(ctx));
        closeBtn.setGravity(Gravity.CENTER);
        int cSz = LiquidGlassKit.dpInt(ctx, 30);
        closeBtn.setLayoutParams(new LinearLayout.LayoutParams(cSz, cSz));
        closeBtn.setBackground(LiquidGlassKit.createPillSurface(ctx, false));
        MotionKit.attachLiquidPress(closeBtn, 0.88f, true);
        closeBtn.setOnClickListener(v -> dismissSheet.run());
        header.addView(closeBtn);

        MotionKit.attachSwipeToDismiss(header, root, dismissSheet);
        root.addView(header);
    }

    private static String readStringField(Class<?> cls, Object obj, String name)
    {
        try
        {
            Field f = cls.getDeclaredField(name);
            f.setAccessible(true);
            Object v = f.get(obj);
            return v instanceof String s ? s.trim() : "";
        }
        catch (Throwable ignored) { return ""; }
    }

    private static int readIntField(Class<?> cls, Object obj, String name)
    {
        try
        {
            Field f = cls.getDeclaredField(name);
            f.setAccessible(true);
            return f.getInt(obj);
        }
        catch (Throwable ignored) { return 0; }
    }

    private static boolean invokeBoolMethod(Class<?> cls, Object obj, String name)
    {
        try
        {
            Method m = cls.getDeclaredMethod(name);
            m.setAccessible(true);
            return Boolean.TRUE.equals(m.invoke(obj));
        }
        catch (Throwable ignored) { return false; }
    }
}
