package io.github.electroheavenvn.zaloxposed.hooks.custommenu;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.UsingFieldData;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

@SuppressWarnings("rawtypes")
public final class TabMeSettingItemHelper
{
    private static Class<?> tabMeSettingItemClass = null;
    private static Class<? extends Enum> tabMeItemIdEnumClass = null;
    private static Field trackingField = null;
    private static Field titleField = null;
    private static Field descriptionField = null;
    private static Field iconField = null;
    private static Field idField = null;
    private static Method setDesc = null;
    private static Method tabMeViewGetItemList = null;

    private static volatile boolean trackingSearchAttempted = false;
    private static volatile boolean fieldsResolved = false;

    public static void Init(DexKitBridge bridge, ClassLoader classLoader) throws Exception
    {
        Init(() -> bridge, classLoader);
    }

    public static void Init(Supplier<DexKitBridge> bridgeSupplier, ClassLoader classLoader) throws Exception
    {
        Init(bridgeSupplier, classLoader, true);
    }

    public static void Init(Supplier<DexKitBridge> bridgeSupplier, ClassLoader classLoader, boolean allowDisassemble) throws Exception
    {
        tabMeSettingItemClass = HookDescriptorCache.getCachedClass("tabMe.itemClass", classLoader);
        if (tabMeSettingItemClass == null)
        {
            DexKitBridge bridge = bridgeSupplier != null ? bridgeSupplier.get() : null;
            if (bridge != null)
            {
                List<ClassData> classes = bridge.findClass(FindClass.create()
                    .matcher(ClassMatcher.create()
                        .addUsingString("SettingData(id=", StringMatchType.Equals)
                        .addUsingString(", icon=", StringMatchType.Equals)
                        .addUsingString(", title=", StringMatchType.Equals)
                        .addUsingString(", desc=", StringMatchType.Equals)
                        .addUsingString(", type=", StringMatchType.Equals)
                        .addUsingString(")", StringMatchType.Equals)
                        .addMethod(MethodMatcher.create().name("hashCode"))
                        .addMethod(MethodMatcher.create().name("toString"))
                    ));
                if (classes.isEmpty())
                    Logger.e("Target class not found");
                else
                {
                    tabMeSettingItemClass = classes.get(0).getInstance(classLoader);
                    HookDescriptorCache.putClass("tabMe.itemClass", tabMeSettingItemClass);
                }
            }
        }

        Class<?> cachedEnum = HookDescriptorCache.getCachedClass("tabMe.itemIdEnum", classLoader);
        if (cachedEnum != null && Enum.class.isAssignableFrom(cachedEnum))
        {
            tabMeItemIdEnumClass = cachedEnum.asSubclass(Enum.class);
        }
        else
        {
            DexKitBridge bridge = bridgeSupplier != null ? bridgeSupplier.get() : null;
            if (bridge != null)
            {
                List<ClassData> classes = bridge.findClass(FindClass.create()
                    .matcher(ClassMatcher.create()
                        .addFieldForName("UNKNOWN")
                        .addFieldForName("PROFILE")
                        .addFieldForName("QUICK_ACTION")
                        .addFieldForName("MY_QR")
                        .addFieldForName("SAVED_MESSAGE")
                        .addFieldForName("MY_OA")
                        .addFieldForName("ACCOUNT")
                        .addFieldForName("PRIVACY")
                        .addFieldForName("QR_WALLET")
                        .addFieldForName("BA_TOOL")
                        .addFieldForName("BA_IAP")
                        .addFieldForName("TOOL_STORAGE")
                        .addFieldForName("ZALO_CLOUD")
                        .addFieldForName("PROMOTE_BA")
                    ));
                if (classes.isEmpty())
                    Logger.e("Target enum not found");
                else
                {
                    tabMeItemIdEnumClass = classes.get(0).getInstance(classLoader).asSubclass(Enum.class);
                    HookDescriptorCache.putClass("tabMe.itemIdEnum", tabMeItemIdEnumClass);
                }
            }
        }

        MethodData getItemListMethodData = null;
        tabMeViewGetItemList = HookDescriptorCache.getCachedMethod("tabMe.getItemList", classLoader);
        if (tabMeViewGetItemList == null)
        {
            DexKitBridge bridge = bridgeSupplier != null ? bridgeSupplier.get() : null;
            if (bridge != null)
            {
                List<MethodData> methods = bridge.findMethod(FindMethod.create()
                    .matcher(MethodMatcher.create()
                        .declaredClass("com.zing.zalo.ui.maintab.me.TabMeView")
                        .modifiers(Modifier.STATIC)
                        .returnType("java.util.ArrayList")
                        .addUsingString("tab_me_privacy", StringMatchType.Equals)
                        .addUsingString("tab_me_tool_storage", StringMatchType.Equals)
                        .addUsingString("tab_me_account_and_security", StringMatchType.Equals)
                        .addUsingString("tab_me_business_tools", StringMatchType.Equals)
                    ));
                if (methods.isEmpty())
                    Logger.e("Target method not found 1");
                else
                {
                    getItemListMethodData = methods.get(0);
                    tabMeViewGetItemList = getItemListMethodData.getMethodInstance(classLoader);
                    HookDescriptorCache.putMethod("tabMe.getItemList", tabMeViewGetItemList);
                }
            }
        }

        if (tabMeSettingItemClass != null)
        {
            setDesc = HookDescriptorCache.getCachedMethod("tabMe.setDesc", classLoader);
            if (setDesc == null)
            {
                DexKitBridge bridge = bridgeSupplier != null ? bridgeSupplier.get() : null;
                if (bridge != null)
                {
                    List<MethodData> methods = bridge.findMethod(FindMethod.create()
                        .matcher(MethodMatcher.create()
                            .declaredClass(tabMeSettingItemClass)
                            .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                            .returnType("void")
                            .paramCount(1)
                            .paramTypes("java.lang.String")
                        ));
                    if (methods.isEmpty())
                        Logger.e("Target method not found 2");
                    else
                    {
                        setDesc = methods.get(0).getMethodInstance(classLoader);
                        HookDescriptorCache.putMethod("tabMe.setDesc", setDesc);
                    }
                }
            }
            // Fast path: cached field name -> DexKit usingFields (zero dexlib2 heap!) -> Disassemble fallback
            resolveTrackingFieldLocked(getItemListMethodData, allowDisassemble);
        }
    }

    private static synchronized void resolveTrackingFieldLocked()
    {
        resolveTrackingFieldLocked(null, true);
    }

    private static synchronized void resolveTrackingFieldLocked(MethodData methodData, boolean allowDisassemble)
    {
        if (trackingField != null || trackingSearchAttempted || tabMeSettingItemClass == null)
            return;
        try
        {
            String cachedFieldName = HookDescriptorCache.getString("tabMe.trackingField");
            if (cachedFieldName != null && !cachedFieldName.isEmpty())
            {
                try
                {
                    trackingField = tabMeSettingItemClass.getDeclaredField(cachedFieldName);
                    trackingField.setAccessible(true);
                    trackingSearchAttempted = true;
                    return;
                }
                catch (NoSuchFieldException ignored) {}
            }

            // Fast native DexKit lookup: record all String fields written on SettingData in P6
            // so LateInit can identify trackingField deterministically by subtracting title & desc
            // without ever running dexlib2 Disassemble.
            if (methodData != null)
            {
                try
                {
                    String itemClsName = tabMeSettingItemClass.getName();
                    java.util.LinkedHashSet<String> writtenNames = new java.util.LinkedHashSet<>();
                    for (UsingFieldData uf : methodData.getUsingFields())
                    {
                        if (uf.getUsingType() != org.luckypray.dexkit.result.FieldUsingType.Write)
                            continue;
                        var fd = uf.getField();
                        if (itemClsName.equals(fd.getDeclaredClassName()) && "java.lang.String".equals(fd.getTypeName()))
                        {
                            writtenNames.add(fd.getName());
                        }
                    }
                    if (!writtenNames.isEmpty())
                    {
                        HookDescriptorCache.putString("tabMe.writeStringFields", String.join(",", writtenNames));
                    }
                    if (writtenNames.size() == 1)
                    {
                        String only = writtenNames.iterator().next();
                        trackingField = tabMeSettingItemClass.getDeclaredField(only);
                        trackingField.setAccessible(true);
                        trackingSearchAttempted = true;
                        HookDescriptorCache.putString("tabMe.trackingField", trackingField.getName());
                        return;
                    }
                }
                catch (Throwable ignored) {}
            }

            if (!allowDisassemble || tabMeViewGetItemList == null)
                return;
            trackingSearchAttempted = true;
            ArrayList<Instruction> instructions = Utils.Disassemble(tabMeViewGetItemList);
            for (int i = 0; i < instructions.size() - 1; i++)
            {
                Instruction instruction = instructions.get(i);
                Opcode op = instruction.getOpcode();
                if (op != Opcode.CONST_STRING && op != Opcode.CONST_STRING_JUMBO)
                    continue;
                ReferenceInstruction refInstruction = (ReferenceInstruction) instruction;
                if (!(refInstruction.getReference() instanceof StringReference stringRef))
                    continue;
                if (!"tab_me_privacy".equals(stringRef.getString()))
                    continue;
                Instruction nextInstruction = instructions.get(i + 1);
                if (nextInstruction.getOpcode() != Opcode.IPUT_OBJECT)
                    continue;
                if (!(nextInstruction instanceof ReferenceInstruction referenceInstruction))
                    continue;
                FieldReference field = (FieldReference) referenceInstruction.getReference();
                trackingField = tabMeSettingItemClass.getDeclaredField(field.getName());
                trackingField.setAccessible(true);
                HookDescriptorCache.putString("tabMe.trackingField", trackingField.getName());
                break;
            }
        }
        catch (Throwable t)
        {
            Logger.e("TabMeSettingItemHelper.resolveTrackingField failed", t);
        }
    }

    private static synchronized void LateInit() throws Exception
    {
        if (tabMeSettingItemClass == null || tabMeItemIdEnumClass == null)
            throw new IllegalStateException("TabMeSettingItemHelper not initialized");
        if (trackingField == null && !trackingSearchAttempted)
            resolveTrackingFieldLocked();
        if (fieldsResolved)
            return;
        fieldsResolved = true;
        Object templateInstance = CreateNew(SettingItemID.TOOL_STORAGE, 12345, "title12345");
        if (setDesc != null)
            setDesc.invoke(templateInstance, "desc67890");
        for (Field field : tabMeSettingItemClass.getDeclaredFields())
        {
            boolean oldAccessible = field.isAccessible();
            field.setAccessible(true);
            if (field.getType() == String.class)
            {
                if ("title12345".equals(field.get(templateInstance)))
                {
                    titleField = field;
                    continue;
                }
                if ("desc67890".equals(field.get(templateInstance)))
                {
                    descriptionField = field;
                    continue;
                }
            }
            if (field.getType() == int.class)
            {
                if (field.getInt(templateInstance) == 12345)
                {
                    iconField = field;
                    continue;
                }
            }
            if (field.getType() == tabMeItemIdEnumClass)
            {
                idField = field;
                continue;
            }
            field.setAccessible(oldAccessible);
        }
        // Derive trackingField from cached P6 written String fields by subtracting title & desc
        if (trackingField == null)
        {
            String writtenCsv = HookDescriptorCache.getString("tabMe.writeStringFields");
            if (writtenCsv != null && !writtenCsv.isEmpty())
            {
                for (String name : writtenCsv.split(","))
                {
                    if (name.isEmpty()) continue;
                    if (titleField != null && name.equals(titleField.getName())) continue;
                    if (descriptionField != null && name.equals(descriptionField.getName())) continue;
                    try
                    {
                        Field f = tabMeSettingItemClass.getDeclaredField(name);
                        if (f.getType() == String.class)
                        {
                            f.setAccessible(true);
                            trackingField = f;
                            HookDescriptorCache.putString("tabMe.trackingField", f.getName());
                            break;
                        }
                    }
                    catch (NoSuchFieldException ignored) {}
                }
            }
        }
        if (trackingField == null)
            Logger.w("LateInit: trackingField not found");
        if (titleField == null)
            Logger.w("LateInit: titleField not found");
        if (descriptionField == null)
            Logger.w("LateInit: descriptionField not found");
        if (iconField == null)
            Logger.w("LateInit: iconField not found");
        if (idField == null)
            Logger.w("LateInit: idField not found");
    }

    public static Object CreateNew(SettingItemID id, int icon, String title) throws Exception
    {
        return tabMeSettingItemClass
            .getDeclaredConstructor(tabMeItemIdEnumClass, int.class, String.class, int.class, int.class)
            .newInstance(MapSettingItemIDToEnum(id), icon, title, 0, 24);
    }
    public static Object CreateNew(SettingItemID id, String drawableName, String title) throws Exception
    {
        return tabMeSettingItemClass
            .getDeclaredConstructor(tabMeItemIdEnumClass, int.class, String.class, int.class, int.class)
            .newInstance(MapSettingItemIDToEnum(id), Utils.GetDrawableResourceIdByName(drawableName), title, 0, 24);
    }

    public static String GetTracking(Object tabMeSettingItem) throws Exception
    {
        CheckType(tabMeSettingItem);
        LateInit();
        return trackingField != null ? (String)trackingField.get(tabMeSettingItem) : null;
    }

    public static void SetTracking(Object tabMeSettingItem, String value) throws Exception
    {
        CheckType(tabMeSettingItem);
        LateInit();
        if (trackingField != null)
            trackingField.set(tabMeSettingItem, value);
    }

    public static String GetTitle(Object tabMeSettingItem) throws Exception
    {
        CheckType(tabMeSettingItem);
        LateInit();
        return titleField != null ? (String)titleField.get(tabMeSettingItem) : null;
    }

    public static void SetTitle(Object tabMeSettingItem, String value) throws Exception
    {
        CheckType(tabMeSettingItem);
        LateInit();
        if (titleField != null)
            titleField.set(tabMeSettingItem, value);
    }

    public static String GetDescription(Object tabMeSettingItem) throws Exception
    {
        CheckType(tabMeSettingItem);
        LateInit();
        return descriptionField != null ? (String)descriptionField.get(tabMeSettingItem) : null;
    }

    public static void SetDescription(Object tabMeSettingItem, String value) throws Exception
    {
        CheckType(tabMeSettingItem);
        LateInit();
        if (descriptionField != null)
            descriptionField.set(tabMeSettingItem, value);
    }

    public static int GetIcon(Object tabMeSettingItem) throws Exception
    {
        CheckType(tabMeSettingItem);
        LateInit();
        return iconField.getInt(tabMeSettingItem);
    }

    public static void SetIcon(Object tabMeSettingItem, int value) throws Exception
    {
        CheckType(tabMeSettingItem);
        LateInit();
        iconField.setInt(tabMeSettingItem, value);
    }

    public static void SetIcon(Object tabMeSettingItem, String drawableName) throws Exception
    {
        CheckType(tabMeSettingItem);
        LateInit();
        iconField.setInt(tabMeSettingItem, Utils.GetDrawableResourceIdByName(drawableName));
    }

    public static SettingItemID GetID(Object tabMeSettingItem) throws Exception
    {
        CheckType(tabMeSettingItem);
        LateInit();
        Enum<?> enumValue = (Enum<?>)idField.get(tabMeSettingItem);
        if (enumValue == null)
            return null;
        return MapEnumToSettingItemID(enumValue);
    }

    public static void SetID(Object tabMeSettingItem, SettingItemID value) throws Exception
    {
        CheckType(tabMeSettingItem);
        LateInit();
        idField.set(tabMeSettingItem, MapSettingItemIDToEnum(value));
    }
 
    @SuppressWarnings("unchecked")
    private static Enum<?> MapSettingItemIDToEnum(SettingItemID id)
    {
        return Enum.valueOf(tabMeItemIdEnumClass, id.name());
    }

    private static SettingItemID MapEnumToSettingItemID(Enum<?> enumValue)
    {
        return SettingItemID.valueOf(enumValue.name());
    }

    private static void CheckType(Object tabMeSettingItem) throws IllegalArgumentException
    {
        if (!tabMeSettingItemClass.isInstance(tabMeSettingItem))
            throw new IllegalArgumentException("Object is not an instance of SettingItem");
    }
}
