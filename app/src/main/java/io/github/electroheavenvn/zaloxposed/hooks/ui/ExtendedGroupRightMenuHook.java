package io.github.electroheavenvn.zaloxposed.hooks.ui;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;
import io.github.electroheavenvn.zaloxposed.utilities.Utils;

import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

public class ExtendedGroupRightMenuHook extends BaseHook
{
    @SuppressWarnings({"rawtypes", "unchecked"})
    @Override
    public void hook() throws Throwable
    {
        List<Method> targets = cachedMethods("hook.extGroupRight", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("java.util.ArrayList")
                .paramCount(0)
                .addUsingString("tip.csc.rightmenu.addmember", StringMatchType.Equals)
                .addUsingNumber(58) // change owner
                .addUsingNumber(40) // disband
                .addUsingNumber(74) // about communities
                .addUsingNumber(75) // upgrade to community
            )));
        if (targets.isEmpty())
        {
            Logger.e("Target method not found");
            return;
        }
        for (Method method : targets)
        {
            Logger.i("Hooking: " + method);
            module.hook(method).intercept(chain ->
            {
                Object raw = chain.proceed();
                if (!(raw instanceof ArrayList result) || result.isEmpty() || !Config.getEnableExtendedGroupRightMenu())
                    return raw;
                try
                {
                    Object element = result.get(result.size() - 1);
                    if (element == null) return result;
                    Class<?> clazz = element.getClass();
                    Constructor<?> ctor = clazz.getConstructor(int.class, int.class, int.class, boolean.class, boolean.class);
                    addMenuItemIfValid(result, ctor, 68, "ic_countdown", "str_disappear_messages", false, true);
                    addMenuItemIfValid(result, ctor, 23, "ic_group", "str_nickname_in_group", true, false);
                    addMenuItemIfValid(result, ctor, 75, "ic_right_menu_chevron_double_up_line_24", "str_right_menu_upgrade_to_community", true, false);
                    addMenuItemIfValid(result, ctor, 40, "ic_disband", "str_community_settings_delete_community", true, false);
                }
                catch (Throwable t)
                {
                    Logger.e("ExtendedGroupRightMenuHook failed", t);
                }
                return result;
            });
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void addMenuItemIfValid(
        ArrayList result, Constructor<?> ctor, int id,
        String iconName, String titleName, boolean lineSep, boolean blankSep) throws Exception
    {
        int iconId = Utils.GetDrawableResourceIdByName(iconName);
        int titleId = Utils.GetResourceIdByName(titleName);
        if (iconId != 0 && titleId != 0)
            result.add(ctor.newInstance(id, iconId, titleId, lineSep, blankSep));
    }
}