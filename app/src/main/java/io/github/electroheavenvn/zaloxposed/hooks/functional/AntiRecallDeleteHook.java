package io.github.electroheavenvn.zaloxposed.hooks.functional;

import io.github.electroheavenvn.zaloxposed.hooks.BaseHook;
import io.github.electroheavenvn.zaloxposed.utilities.Config;
import io.github.electroheavenvn.zaloxposed.utilities.CoreUtilityHelper;
import io.github.electroheavenvn.zaloxposed.utilities.HookDescriptorCache;
import io.github.electroheavenvn.zaloxposed.utilities.HookHealthRegistry;
import io.github.electroheavenvn.zaloxposed.utilities.Logger;

import org.json.JSONArray;
import org.json.JSONObject;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

public class AntiRecallDeleteHook extends BaseHook
{
    @Override
    public void hook() throws Throwable
    {
        List<Method> targets = cachedMethods("hook.antiRecallDelete", b -> b.findMethod(FindMethod.create()
            .matcher(MethodMatcher.create()
                .modifiers(Modifier.PUBLIC | Modifier.FINAL)
                .returnType("void")
                .paramCount(8)
                .paramTypes("java.lang.String", "int", "int", "org.json.JSONObject", "int", "boolean", "long", null)
                .addUsingString("PullMessage", StringMatchType.Equals)
                .addUsingString("ChatPacketHandler", StringMatchType.Equals)
                .addUsingNumber(15000)
            )));
        if (targets.isEmpty())
        {
            Logger.e("Target method not found");
            HookHealthRegistry.report("anti_recall", "Chống thu hồi & xoá tin", "Anti-Recall & Delete", false, "Handler not found");
            return;
        }
        int hooked = 0;
        for (Method method2 : targets)
        {
            Logger.i("Hooking: " + method2);
            module.hook(method2).intercept(chain ->
            {
                if (!Config.getEnableAntiRecall() && !Config.getEnableAntiDelete())
                    return chain.proceed();
                Object arg3 = chain.getArg(3);
                if (!(arg3 instanceof JSONObject))
                    return chain.proceed();
                if (!processMsgPayload((JSONObject)arg3))
                    return chain.proceed();
                return chain.proceed();
            });
            hooked++;
        }
        HookHealthRegistry.report("anti_recall", "Chống thu hồi & xoá tin", "Anti-Recall & Delete", hooked > 0, hooked + " handler(s)");
    }

    private static boolean processMsgPayload(JSONObject msgPayload)
    {
        boolean modified = false;
        if (msgPayload == null || !msgPayload.has("msg"))
            return false;
        JSONArray msgArray = msgPayload.optJSONArray("msg");
        if (msgArray == null)
            return false;

        for (int i = 0; i < msgArray.length(); i++)
        {
            try
            {
                JSONObject wrapper = msgArray.optJSONObject(i);
                if (wrapper == null) continue;
                JSONObject msgObject = wrapper.optJSONObject("text");
                if (msgObject == null || !msgObject.has("type"))
                    continue;
                JSONObject dataObject = msgObject.optJSONObject("data");
                if (dataObject == null)
                    continue;
                String type = msgObject.optString("type", "");
                if (type.equals("chat.undo") && Config.getEnableAntiRecall())
                {
                    long senderId = dataObject.getLong("fromU");
                    if (!Config.getAntiRecallIncludeMe() && String.valueOf(senderId).equals(CoreUtilityHelper.GetCurrentUserID()))
                        continue;
                    Object rawAttach = dataObject.opt("attach");
                    JSONObject attachObj = (rawAttach instanceof JSONObject ao) ? ao
                        : (rawAttach instanceof String s && s.trim().startsWith("{") ? new JSONObject(s) : null);
                    if (attachObj == null) continue;
                    long cliMsgId = attachObj.getLong("cliMsgId");
                    long globalMsgId = attachObj.getLong("globalMsgId");
                    long ts = dataObject.optLong("ts", System.currentTimeMillis());

                    JSONObject fakeQuote = new JSONObject();
                    fakeQuote.put("ownerId", senderId);
                    fakeQuote.put("gOwnerId", JSONObject.NULL);
                    fakeQuote.put("cliMsgId", cliMsgId);
                    fakeQuote.put("globalMsgId", globalMsgId);
                    fakeQuote.put("cliMsgType", 1);
                    fakeQuote.put("ts", ts);
                    fakeQuote.put("msg", "Jump to message");
                    fakeQuote.put("attach", "{\"properties\":{\"color\":0,\"size\":0,\"type\":0,\"subType\":0,\"ext\":\"{\\\"shouldParseLinkOrContact\\\":0}\"},\"msgBubbleLayoutType\":0,\"generatedBy\":\"AntiRecallDeleteHook\"}");
                    fakeQuote.put("fromD", "zaloXpose by Cale Nguy3n");
                    fakeQuote.put("ttl", 0);

                    JSONObject paramsExt = new JSONObject();
                    paramsExt.put("notifyActionCate", 0);
                    paramsExt.put("containType", 0);
                    paramsExt.put("forceNotify", 0);
                    paramsExt.put("notifyTTL", 0);
                    paramsExt.put("countUnread", 1);
                    paramsExt.put("platformType", 0);
                    paramsExt.put("refactorType", 0);

                    // Mutate in-place only after all required fields parsed cleanly
                    msgObject.put("type", "webchat");
                    dataObject.put("msg", "Message recalled");
                    dataObject.put("attach", "");
                    dataObject.put("quote", fakeQuote);
                    dataObject.put("paramsExt", paramsExt);
                    modified = true;
                }
                else if (type.equals("chat.delete") && Config.getEnableAntiDelete())
                {
                    Object rawAttach = dataObject.opt("attach");
                    JSONObject attachObj = (rawAttach instanceof JSONObject ao) ? ao
                        : (rawAttach instanceof String s && s.trim().startsWith("{") ? new JSONObject(s) : null);
                    if (attachObj == null) continue;
                    JSONArray contents = attachObj.optJSONArray("contents");
                    if (contents == null || contents.length() == 0) continue;
                    JSONObject content = contents.optJSONObject(contents.length() - 1);
                    if (content == null) continue;
                    long deleterId = dataObject.getLong("fromU");
                    if (!Config.getAntiDeleteIncludeMyDeletion() && String.valueOf(deleterId).equals(CoreUtilityHelper.GetCurrentUserID()))
                        continue;

                    long ownerId = content.getLong("uidFrom");
                    long cliDelId = content.getLong("clientDelMsgId");
                    long globalDelId = content.getLong("globalDelMsgId");
                    long ts = dataObject.optLong("ts", cliDelId);

                    JSONObject fakeQuote = new JSONObject();
                    fakeQuote.put("ownerId", ownerId);
                    fakeQuote.put("gOwnerId", JSONObject.NULL);
                    fakeQuote.put("cliMsgId", cliDelId);
                    fakeQuote.put("globalMsgId", globalDelId);
                    fakeQuote.put("cliMsgType", 1);
                    fakeQuote.put("ts", ts);
                    fakeQuote.put("msg", contents.length() > 1 ? "Jump to first deleted message" : "Jump to message");
                    fakeQuote.put("attach", "{\"properties\":{\"color\":0,\"size\":0,\"type\":0,\"subType\":0,\"ext\":\"{\\\"shouldParseLinkOrContact\\\":0}\"},\"msgBubbleLayoutType\":0,\"generatedBy\":\"AntiRecallDeleteHook\"}");
                    fakeQuote.put("fromD", "zaloXpose by Cale Nguy3n");
                    fakeQuote.put("ttl", 0);

                    JSONObject paramsExt = new JSONObject();
                    paramsExt.put("notifyActionCate", 0);
                    paramsExt.put("containType", 0);
                    paramsExt.put("forceNotify", 0);
                    paramsExt.put("notifyTTL", 0);
                    paramsExt.put("countUnread", 1);
                    paramsExt.put("platformType", 0);
                    paramsExt.put("refactorType", 0);

                    msgObject.put("type", "webchat");
                    dataObject.put("msg", contents.length() > 1 ? (contents.length() + " messages deleted") : "Message deleted");
                    dataObject.put("attach", "");
                    dataObject.put("quote", fakeQuote);
                    dataObject.put("paramsExt", paramsExt);
                    modified = true;
                }
            }
            catch (Exception e)
            {
                Logger.e("AntiRecallDeleteHook item parse error", e);
            }
        }
        return modified;
    }
}