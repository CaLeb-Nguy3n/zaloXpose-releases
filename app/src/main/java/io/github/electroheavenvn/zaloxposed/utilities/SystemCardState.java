package io.github.electroheavenvn.zaloxposed.utilities;

import org.json.JSONObject;

/**
 * Manages pending Zalo System / Group Event Banner Cards.
 * Default mode (`MODE_HD_BANNER_PHOTO`) renders an authentic 1200x780 HD Zalo System Card PNG
 * right on the device and dispatches it via Zalo's native HD photo pipeline (`type=31`, `j20.k0`),
 * so EVERY recipient on iOS, Android, and PC sees a crystal-clear full-width system banner
 * with ZERO link-preview distortion and ZERO browser popup!
 */
public final class SystemCardState
{
    private SystemCardState() {}

    public static final int MODE_HD_BANNER_PHOTO = 0; // msgType = 31 (j20.k0) — HD visual banner card!
    public static final int MODE_NATIVE_ECARD    = 1; // msgType = 21 (j20.x)  — native ChatRowEcard

    public static final class CardSpec
    {
        public final int mode;
        public final String title;
        public final String description;
        public final String source;
        public final String iconType;
        public final int colorStart;
        public final int colorEnd;

        public CardSpec(int mode, String title, String description, String source, String iconType, int colorStart, int colorEnd)
        {
            this.mode = mode;
            this.title = title != null ? title : "";
            this.description = description != null ? description : "";
            this.source = source != null ? source.trim() : "";
            this.iconType = (iconType != null && !iconType.isEmpty()) ? iconType : "key";
            this.colorStart = colorStart;
            this.colorEnd = colorEnd;
        }
    }

    public static final class Preset
    {
        public final String id;
        public final String chipLabel;
        public final String title;
        public final String description;
        public final String source;
        public final String iconType;
        public final int bannerStartColor;
        public final int bannerEndColor;

        public Preset(String id, String chipLabel, String title, String description, String source, String iconType, int c1, int c2)
        {
            this.id = id;
            this.chipLabel = chipLabel;
            this.title = title;
            this.description = description;
            this.source = source;
            this.iconType = iconType;
            this.bannerStartColor = c1;
            this.bannerEndColor = c2;
        }
    }

    public static final Preset[] PRESETS = {
        new Preset(
            "owner",
            "Trưởng nhóm",
            "Bạn trở thành trưởng nhóm",
            "Đã trao lại quyền trưởng nhóm cho bạn.",
            "Quản lý nhóm",
            "key",
            0xFF1A8CFF, 0xFF0052D4
        ),
        new Preset(
            "admin",
            "Phó nhóm",
            "Bạn trở thành Phó nhóm",
            "Trưởng nhóm đã chỉ định bạn làm Phó nhóm quản lý cộng đồng.",
            "Xem quyền quản trị",
            "admin",
            0xFF2563EB, 0xFF1D4ED8
        ),
        new Preset(
            "system",
            "Hệ thống Zalo",
            "Thông báo từ Hệ thống Zalo",
            "Cuộc trò chuyện này vừa được kích hoạt tính năng nâng cao.",
            "Xem chi tiết",
            "zalo",
            0xFF0A6CFF, 0xFF0343B8
        ),
        new Preset(
            "birthday",
            "Sinh nhật",
            "Chúc mừng sinh nhật!",
            "Chúc bạn một ngày thật rực rỡ, nhiều sức khoẻ và ngập tràn niềm vui.",
            "Gửi lời chúc",
            "birthday",
            0xFF7C3AED, 0xFFDB2777
        ),
        new Preset(
            "event",
            "Sự kiện",
            "Lời mời tham gia sự kiện nhóm",
            "Nhấn để xem thời gian, địa điểm và xác nhận tham gia cùng mọi người.",
            "Xem lịch hẹn",
            "event",
            0xFF059669, 0xFF0D9488
        ),
        new Preset(
            "game",
            "Phòng Game",
            "Lời mời vào tổ đội chiến game",
            "Phòng đã sẵn sàng — vào ngay kẻo lỡ trận đấu cực căng!",
            "Tham gia ngay",
            "game",
            0xFFEA580C, 0xFFDC2626
        )
    };

    private static volatile CardSpec armedCard = null;

    public static void armCard(CardSpec spec) { armedCard = spec; }
    public static CardSpec peekArmed() { return armedCard; }
    public static CardSpec consumeArmed()
    {
        CardSpec c = armedCard;
        armedCard = null;
        return c;
    }
    public static void clear() { armedCard = null; }

    /**
     * Quick slash commands directly in the chat input bar:
     *  /owner [tên]                        -> HD "Bạn trở thành trưởng nhóm" golden-key card
     *  /admin [tên]                        -> HD "Bạn trở thành Phó nhóm" shield card
     *  /sys Tiêu đề | Mô tả [| Chân thẻ]   -> HD Zalo System card
     *  /bday Tiêu đề | Lời chúc            -> HD Birthday celebration card
     *  /ecard Tiêu đề | Mô tả              -> Native ChatRowEcard (type 21)
     */
    public static CardSpec parseSlashCommand(String raw)
    {
        if (raw == null) return null;
        String text = raw.trim();
        if (!text.startsWith("/")) return null;
        String lower = text.toLowerCase();

        if (lower.equals("/owner") || lower.startsWith("/owner "))
        {
            String arg = text.length() > 6 ? text.substring(6).trim() : "";
            String desc = arg.isEmpty()
                ? "Đã trao lại quyền trưởng nhóm cho bạn."
                : arg + " đã trao lại quyền trưởng nhóm cho bạn.";
            return new CardSpec(MODE_HD_BANNER_PHOTO, "Bạn trở thành trưởng nhóm", desc, "Quản lý nhóm", "key", 0xFF1A8CFF, 0xFF0052D4);
        }

        if (lower.equals("/admin") || lower.startsWith("/admin "))
        {
            String arg = text.length() > 6 ? text.substring(6).trim() : "";
            String desc = arg.isEmpty()
                ? "Trưởng nhóm đã chỉ định bạn làm Phó nhóm."
                : arg + " đã chỉ định bạn làm Phó nhóm.";
            return new CardSpec(MODE_HD_BANNER_PHOTO, "Bạn trở thành Phó nhóm", desc, "Xem quyền quản trị", "admin", 0xFF2563EB, 0xFF1D4ED8);
        }

        if (lower.startsWith("/sys "))
        {
            String body = text.substring(5).trim();
            if (body.isEmpty()) return null;
            String[] parts = body.split("\\|", -1);
            String title = parts.length > 0 ? parts[0].trim() : "";
            if (title.isEmpty()) return null;
            String desc = parts.length > 1 && !parts[1].trim().isEmpty() ? parts[1].trim() : "Thông báo hệ thống Zalo";
            String footer = parts.length > 2 && !parts[2].trim().isEmpty() ? parts[2].trim() : "Xem chi tiết";
            return new CardSpec(MODE_HD_BANNER_PHOTO, title, desc, footer, "zalo", 0xFF0A6CFF, 0xFF0343B8);
        }

        if (lower.startsWith("/bday "))
        {
            String body = text.substring(6).trim();
            if (body.isEmpty()) return null;
            String[] parts = body.split("\\|", -1);
            String title = parts.length > 0 ? parts[0].trim() : "";
            if (title.isEmpty()) return null;
            String desc = parts.length > 1 && !parts[1].trim().isEmpty() ? parts[1].trim() : "Chúc mừng sinh nhật thật vui vẻ!";
            return new CardSpec(MODE_HD_BANNER_PHOTO, title, desc, "Gửi lời chúc", "birthday", 0xFF7C3AED, 0xFFDB2777);
        }

        if (lower.startsWith("/ecard "))
        {
            String body = text.substring(7).trim();
            if (body.isEmpty()) return null;
            String[] parts = body.split("\\|", -1);
            String title = parts.length > 0 ? parts[0].trim() : "";
            if (title.isEmpty()) return null;
            String desc = parts.length > 1 && !parts[1].trim().isEmpty() ? parts[1].trim() : "Thông báo hệ thống";
            return new CardSpec(MODE_NATIVE_ECARD, title, desc, "Zalo System", "zalo", 0xFF1A8CFF, 0xFF0052D4);
        }

        return null;
    }

    public static JSONObject buildNativeEcardJson(CardSpec card)
    {
        if (card == null) return null;
        try
        {
            JSONObject titleInfo = new JSONObject();
            titleInfo.put("text", card.title);
            JSONObject descInfo = new JSONObject();
            descInfo.put("text", card.description);

            JSONObject paramsObj = new JSONObject();
            paramsObj.put("header", card.source.isEmpty() ? "Zalo System" : card.source);
            paramsObj.put("layoutType", 1);
            paramsObj.put("notifyTxt", card.title);
            paramsObj.put("previewTxt", card.title + " - " + card.description);
            paramsObj.put("titleInfo", titleInfo);
            paramsObj.put("descInfo", descInfo);

            JSONObject root = new JSONObject();
            root.put("title", card.title);
            root.put("description", card.description);
            root.put("thumb", "");
            root.put("href", "");
            root.put("childnumber", 0);
            root.put("action", "show.ecard");
            root.put("params", paramsObj.toString());
            return root;
        }
        catch (Throwable t)
        {
            Logger.e("buildNativeEcardJson failed", t);
            return null;
        }
    }
}
