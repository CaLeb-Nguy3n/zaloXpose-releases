package io.github.electroheavenvn.zaloxposed.hooks.functional;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class EnableShareHiddenStickerPackHook extends BaseHook
{
    static Field isHiddenField = null;
    volatile Object stickerInstance = null;
    final Map<Object, Integer> stickerMap = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    static Method toJsonMethod = null;
    private static final ThreadLocal<Integer> inStickerOptionsDepth = ThreadLocal.withInitial(() -> 0);

    @Override
    public void hook() throws Throwable
    {
        // Avoid installing a global bootclasspath Collections$SynchronizedMap.get hook & dexlib2
        // disassemble pass unless the user actually enabled hidden sticker sharing.
        if (!Config.getEnableShareHiddenStickerPack())
            return;
        List<Method> toJsonList = cachedMethods("hook.sticker.toJson", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .paramCount(0)
                .returnType("java.lang.String")
                .addUsingString(",\"is_hidden\":", StringMatchType.Equals)
                .addUsingString(",\"iconPreview\":", StringMatchType.Equals)
                .addUsingString(",\"isFree\":", StringMatchType.Equals)
            )));
        if (toJsonList.isEmpty())
        {
            Logger.e("Target method not found");
            return;
        }
        toJsonMethod = toJsonList.get(0);
        // Resolve isHiddenField via cache or eager disassemble before dexlib2 caches are released
        loadFields();
        if (isHiddenField == null)
            return;

        List<Method> optList = cachedMethods("hook.sticker.optionsClick", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("void")
                .paramCount(1)
                .paramTypes("java.lang.Object")
                .addUsingString("tip.csc.sticker.promotion", StringMatchType.Equals)
            )));
        if (optList.isEmpty())
        {
            Logger.e("Target method not found");
            return;
        }
        Method onStickerPackOptionsClicked = optList.get(0);
        if (isDryRun())
            return;
        Config.addOnConfigChangedListener((key, oldValue, newValue) ->
        {
            if (!Config.KEY_ENABLE_SHARE_HIDDEN_STICKER_PACK.equals(key))
                return;
            if (!(newValue instanceof Boolean enabled) || enabled)
                return;
            if (isHiddenField == null)
                return;
            synchronized (stickerMap)
            {
                for (Map.Entry<Object, Integer> entry : stickerMap.entrySet())
                {
                    Object sticker = entry.getKey();
                    Integer originalIsHiddenValue = entry.getValue();
                    if (sticker == null || originalIsHiddenValue == null) continue;
                    try
                    {
                        isHiddenField.set(sticker, originalIsHiddenValue);
                    }
                    catch (Exception e)
                    {
                        Logger.e("Error restoring isHidden value for sticker", e);
                    }
                }
            }
        });

        module.hook(onStickerPackOptionsClicked).intercept(chain ->
        {
            Integer prev = inStickerOptionsDepth.get();
            inStickerOptionsDepth.set((prev != null ? prev : 0) + 1);
            try
            {
                return chain.proceed();
            }
            finally
            {
                int cur = (inStickerOptionsDepth.get() != null ? inStickerOptionsDepth.get() : 1) - 1;
                if (cur <= 0) inStickerOptionsDepth.remove();
                else inStickerOptionsDepth.set(cur);
            }
        });

        Class<?> stickerClass = toJsonMethod.getDeclaringClass();
        Method synchronizedMapClassGet = Class.forName("java.util.Collections$SynchronizedMap", false, classLoader).getDeclaredMethod("get", Object.class);
        Logger.i("Hooking: " + synchronizedMapClassGet);
        module.hook(synchronizedMapClassGet).intercept(chain ->
        {
            // Fast path: O(1) ThreadLocal check with zero global locking or stack walking for all unrelated maps
            Integer depth = inStickerOptionsDepth.get();
            if (depth == null || depth <= 0)
                return chain.proceed();
            if (!Config.getEnableShareHiddenStickerPack())
                return chain.proceed();
            Object key = chain.getArg(0);
            if (!(key instanceof Integer))
                return chain.proceed();
            Object result = chain.proceed();
            if (result != null)
            {
                if (!stickerClass.isInstance(result))
                    return result;
                Integer orig = (Integer) isHiddenField.get(result);
                if (orig != null)
                    stickerMap.putIfAbsent(result, orig);
                isHiddenField.set(result, 0);
                return result;
            }
            Object fallback = stickerInstance;
            if (fallback != null)
                return fallback;
            try
            {
                Constructor<?> constructor = stickerClass.getDeclaredConstructor();
                constructor.setAccessible(true);
                Object created = constructor.newInstance();
                isHiddenField.set(created, 0);
                stickerInstance = created;
                return created;
            }
            catch (Exception e)
            {
                Logger.e("Error creating sticker instance", e);
            }
            return null;
        }); 
    }

    private static synchronized void loadFields() throws NoSuchFieldException, IOException
    {
        if (toJsonMethod == null)
            return;
        if (isHiddenField != null)
            return;
        String cachedName = io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache.getString("hook.sticker.isHiddenField");
        if (cachedName != null && !cachedName.isEmpty())
        {
            try
            {
                isHiddenField = toJsonMethod.getDeclaringClass().getDeclaredField(cachedName);
                isHiddenField.setAccessible(true);
                return;
            }
            catch (NoSuchFieldException ignored) {}
        }
        ArrayList<Instruction> instructions = Utils.Disassemble(toJsonMethod);
        /*
            const-string v1, ",\"is_hidden\":"
            invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
            iget v1, p0, Lw61/g;->n:I       # <<< isHidden field
        */
        for (int i = 0; i < instructions.size() - 2; i++)
        {
            Instruction instruction = instructions.get(i);
            if (instruction.getOpcode() != Opcode.CONST_STRING)
                continue;
            ReferenceInstruction refInstruction = (ReferenceInstruction) instruction;
            if (!(refInstruction.getReference() instanceof StringReference stringRef))
                continue;
            if (!",\"is_hidden\":".equals(stringRef.getString()))
                continue;
            Instruction nextInstruction = instructions.get(i + 1);
            if (nextInstruction.getOpcode() != Opcode.INVOKE_VIRTUAL)
                continue;
            Instruction nextNextInstr = instructions.get(i + 2);
            if (nextNextInstr.getOpcode() != Opcode.IGET)
                continue;
            if (!(nextNextInstr instanceof ReferenceInstruction referenceInstruction))
                continue;
            FieldReference field = (FieldReference)referenceInstruction.getReference();
            String fieldName = field.getName();
            isHiddenField = toJsonMethod.getDeclaringClass().getDeclaredField(fieldName);
            io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache.putString("hook.sticker.isHiddenField", fieldName);
            break;
        }
        if (isHiddenField == null)
        {
            Logger.e("Target field not found");
            return;
        }
        isHiddenField.setAccessible(true);
    }
}