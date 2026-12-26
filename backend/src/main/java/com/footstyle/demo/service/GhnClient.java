package com.footstyle.demo.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.footstyle.demo.exception.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Gọi API Giao Hàng Nhanh (tài liệu: https://developer.ghn.vn). Token và ShopId điền ở ghn.properties (xem ghn.properties.example);
 * chưa điền thì mọi chức năng GHN tắt, nhân viên đổi trạng thái đơn bằng tay như trước. Mặc định dùng môi trường THỬ của GHN.
 */
@Component
public class GhnClient {

    private static final Logger log = LoggerFactory.getLogger(GhnClient.class);
    private static final String GOC = "/shiip/public-api";

    private final String token;
    private final String shopId;
    private final String url;
    private final ObjectMapper json = new ObjectMapper();
    /** Tên tỉnh, phường GHN ít đổi: hỏi một lần cho mỗi lần chạy máy chủ. */
    private final Map<String, JsonNode> diaDanh = new ConcurrentHashMap<>();

    public GhnClient(@Value("${app.ghn.token:}") String token, @Value("${app.ghn.shop-id:}") String shopId,
                     @Value("${app.ghn.url:https://dev-online-gateway.ghn.vn}") String url) {
        this.token = token == null ? "" : token.trim();
        this.shopId = shopId == null ? "" : shopId.trim();
        this.url = url == null ? "" : url.trim().replaceAll("/+$", "");
    }

    public boolean bat() {
        return !token.isEmpty() && !shopId.isEmpty();
    }

    /** Địa chỉ API không phải máy chủ thật của GHN thì đơn tạo ra là đơn thử, không có người tới lấy hàng. */
    public boolean moiTruongThu() {
        return !url.equals("https://online-gateway.ghn.vn");
    }

    /** Trang tra cứu của GHN; đơn ở môi trường thử tra ở trang riêng. */
    public String linkTraCuu(String maVanDon) {
        return (moiTruongThu() ? "https://tracking.ghn.dev/?order_code=" : "https://donhang.ghn.vn/?order_code=")
                + URLEncoder.encode(maVanDon, StandardCharsets.UTF_8);
    }

    public JsonNode taoDon(Map<String, Object> don) {
        return goi("POST", "/v2/shipping-order/create", don);
    }

    public JsonNode chiTiet(String maVanDon) {
        return goi("GET", "/v2/shipping-order/detail?order_code=" + URLEncoder.encode(maVanDon, StandardCharsets.UTF_8), null);
    }

    /** GHN chỉ cho hủy khi chưa lấy hàng. */
    public void huy(String maVanDon) {
        goi("POST", "/v2/switch-status/cancel", Map.of("order_codes", List.of(maVanDon)));
    }

    /** Số tỉnh / thành GHN trả về: dùng để thử token và ShopId (không tạo đơn). */
    public int thu() {
        diaDanh.clear();
        return tinh().size();
    }

    private JsonNode tinh() {
        return diaDanh.computeIfAbsent("tinh", k -> goi("GET", "/v3/master-data/province/all", null));
    }

    /** {tên phường, tên tỉnh} đúng như GHN ghi (địa chỉ 2 cấp từ 01/07/2025), tìm theo tên trên đơn. */
    public String[] diaChi(String phuong, String tinh) {
        JsonNode t = khop(tinh(), tinh);
        if (t == null) throw ApiException.conflict("GHN không có tỉnh / thành \"" + tinh + "\". Kiểm tra lại địa chỉ nhận hàng.");
        String id = t.path("_id").asText();
        JsonNode p = khop(diaDanh.computeIfAbsent("phuong" + id, k -> goi("GET", "/v3/master-data/ward/all-by-province-id?province_id=" + id, null)), phuong);
        if (p == null) {
            throw ApiException.conflict("GHN không có phường / xã \"" + phuong + "\" ở " + t.path("name").asText()
                    + ". Địa chỉ có thể còn theo quận / huyện cũ, bạn tạo vận đơn trên trang của GHN.");
        }
        return new String[] {p.path("name").asText(), t.path("name").asText()};
    }

    /** Khớp đúng cả chữ "Phường / Xã" trước; không có mới bỏ tiền tố, và chỉ nhận khi còn đúng một nơi. */
    static JsonNode khop(JsonNode ds, String ten) {
        if (ds == null || !ds.isArray() || ten == null || ten.isBlank()) return null;
        for (boolean boTienTo : new boolean[] {false, true}) {
            String can = chuan(ten, boTienTo);
            if (can.isEmpty()) continue;
            JsonNode thay = null;
            int so = 0;
            for (JsonNode n : ds) {
                Set<String> cac = new LinkedHashSet<>(List.of(chuan(n.path("name").asText(""), boTienTo)));
                for (JsonNode x : n.path("extension_names")) cac.add(chuan(x.asText(""), boTienTo));
                if (cac.contains(can)) {
                    thay = n;
                    so++;
                }
            }
            if (so == 1) return thay;
        }
        return null;
    }

    private static String chuan(String s, boolean boTienTo) {
        String k = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('đ', 'd')
                .replaceAll("[^a-z0-9]+", " ").trim();
        return boTienTo ? k.replaceFirst("^(thanh pho|tp|tinh|phuong|xa|dac khu|thi tran) ", "") : k;
    }

    /** Trả phần data. Không ghi token ra log. */
    private JsonNode goi(String phuongThuc, String duong, Object than) {
        if (!bat()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa nối Giao Hàng Nhanh (thiếu token hoặc ShopId trong ghn.properties).");
        JsonNode n;
        int ma;
        try {
            HttpURLConnection c = (HttpURLConnection) URI.create(url + GOC + duong).toURL().openConnection();
            try {
                c.setConnectTimeout(5000);
                c.setReadTimeout(10_000);
                c.setRequestMethod(phuongThuc);
                c.setRequestProperty("Token", token);
                c.setRequestProperty("ShopId", shopId);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("Accept", "application/json");
                if (than != null) {
                    c.setDoOutput(true);
                    c.getOutputStream().write(json.writeValueAsBytes(than));
                }
                ma = c.getResponseCode();
                try (InputStream in = ma < 400 ? c.getInputStream() : c.getErrorStream()) {
                    n = json.readTree(in == null ? new byte[0] : in.readAllBytes());
                }
            } finally {
                c.disconnect();
            }
        } catch (IOException | IllegalArgumentException e) {
            log.warn("Không gọi được GHN {}: {}", duong, e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Chưa kết nối được Giao Hàng Nhanh, bạn thử lại sau.");
        }
        if (ma == 401 || ma == 403) throw ApiException.conflict("Token Giao Hàng Nhanh không đúng hoặc không có quyền với ShopId này.");
        if (ma >= 400 || n.path("code").asInt(ma) != 200) {
            String bao = n.path("message").asText("");
            log.warn("GHN từ chối {} ({}): {}", duong, ma, bao);
            if (ma >= 500) throw new ApiException(HttpStatus.BAD_GATEWAY, "Giao Hàng Nhanh đang gặp sự cố, bạn thử lại sau.");
            throw ApiException.conflict("Giao Hàng Nhanh từ chối: " + (bao.isBlank() ? "mã lỗi " + ma : bao));
        }
        return n.path("data");
    }
}
