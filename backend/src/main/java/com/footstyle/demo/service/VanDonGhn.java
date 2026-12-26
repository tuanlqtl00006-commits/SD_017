package com.footstyle.demo.service;

import com.footstyle.demo.entity.HoaDon;
import com.footstyle.demo.entity.LichSuHoaDon;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Vận đơn GHN của một hóa đơn. Không đổi SQL nên mã vận đơn và hành trình nằm trong lich_su_hoa_don: dòng "Gửi Giao Hàng Nhanh" ghi mã,
 * mỗi lần GHN đổi trạng thái thêm một dòng "GHN cập nhật". Đọc ngược lại ở đây.
 */
public record VanDonGhn(String ma, String trangThai, String ten, boolean canXuLy, boolean ketThuc, String link, List<Buoc> hanhTrinh) {

    public record Buoc(String ten, LocalDateTime thoiGian) {
    }

    static final String GUI = "Gửi Giao Hàng Nhanh";
    static final String CAP_NHAT = "GHN cập nhật";
    static final String MOI_TAO = "ready_to_pick";
    static final String HUY = "cancel";

    private static final Pattern MA = Pattern.compile("Mã vận đơn: ([A-Za-z0-9_-]+)");
    private static final Pattern TRANG_THAI = Pattern.compile("\\[([a-z_]+)]");

    /** Mã trạng thái theo tài liệu GHN (Order Status Codes). */
    private static final Map<String, String> TEN = Map.ofEntries(
            Map.entry(MOI_TAO, "Chờ GHN tới lấy hàng"),
            Map.entry("picking", "Nhân viên GHN đang tới lấy hàng"),
            Map.entry("money_collect_picking", "GHN đang thu tiền người gửi"),
            Map.entry("picked", "GHN đã lấy hàng"),
            Map.entry("storing", "Hàng đang ở kho GHN"),
            Map.entry("sorting", "GHN đang phân loại hàng"),
            Map.entry("transporting", "Đang chuyển giữa các kho GHN"),
            Map.entry("delivering", "Đang giao tới người nhận"),
            Map.entry("money_collect_delivering", "GHN đang thu tiền người nhận"),
            Map.entry("delivered", "Đã giao thành công"),
            Map.entry("delivery_fail", "Giao chưa thành công"),
            Map.entry("waiting_to_return", "Chờ hoàn hàng về cửa hàng"),
            Map.entry("return", "Đã yêu cầu hoàn hàng"),
            Map.entry("return_transporting", "Hàng hoàn đang chuyển giữa các kho"),
            Map.entry("return_sorting", "Đang phân loại hàng hoàn"),
            Map.entry("returning", "Hàng đang trên đường về cửa hàng"),
            Map.entry("return_fail", "Hoàn hàng chưa thành công"),
            Map.entry("returned", "Đã hoàn hàng về cửa hàng"),
            Map.entry(HUY, "Vận đơn đã hủy"),
            Map.entry("exception", "Đơn bất thường, cần liên hệ GHN"),
            Map.entry("lost", "GHN báo thất lạc hàng"),
            Map.entry("damage", "GHN báo hàng hư hỏng"),
            Map.entry("scrap", "GHN đã hủy bỏ hàng"));

    private static final Set<String> KET_THUC = Set.of("delivered", "returned", HUY, "exception", "lost", "damage", "scrap");
    private static final Set<String> DANG_GIAO = Set.of("picked", "storing", "sorting", "transporting", "delivering", "money_collect_delivering",
            "delivery_fail", "waiting_to_return", "return", "return_transporting", "return_sorting", "returning", "return_fail");
    private static final Set<String> CAN_XU_LY = Set.of("delivery_fail", "waiting_to_return", "return", "return_transporting", "return_sorting",
            "returning", "return_fail", "returned", HUY, "exception", "lost", "damage", "scrap");

    static String ten(String ma) {
        return TEN.getOrDefault(ma, "Trạng thái GHN: " + ma);
    }

    /** Trạng thái đơn tương ứng; null: chưa đổi (chưa lấy hàng, hủy, thất lạc... để nhân viên tự quyết). */
    static Integer trangThaiDon(String ma) {
        if ("delivered".equals(ma)) return HoaDon.DA_GIAO;
        if ("returned".equals(ma)) return HoaDon.GIAO_THAT_BAI;
        return DANG_GIAO.contains(ma) ? HoaDon.DANG_GIAO : null;
    }

    static String moTaCapNhat(String ma) {
        return ten(ma) + " [" + ma + "]";
    }

    /** Lần gửi gần nhất và hành trình sau đó; null nếu chưa gửi lần nào. lichSu: cũ trước, mới sau. */
    static VanDonGhn tu(List<LichSuHoaDon> lichSu, GhnClient ghn) {
        String ma = null;
        String tt = null;
        List<Buoc> buoc = new ArrayList<>();
        for (LichSuHoaDon l : lichSu) {
            String mo = l.getMoTa() == null ? "" : l.getMoTa();
            if (GUI.equals(l.getHanhDong())) {
                Matcher m = MA.matcher(mo);
                if (!m.find()) continue;
                ma = m.group(1);
                tt = MOI_TAO;
                buoc = new ArrayList<>(List.of(new Buoc(ten(tt), l.getThoiGian())));
            } else if (ma != null && CAP_NHAT.equals(l.getHanhDong())) {
                Matcher m = TRANG_THAI.matcher(mo);
                if (!m.find()) continue;
                tt = m.group(1);
                buoc.add(new Buoc(ten(tt), l.getThoiGian()));
            }
        }
        return ma == null ? null : new VanDonGhn(ma, tt, ten(tt), CAN_XU_LY.contains(tt), KET_THUC.contains(tt),
                ghn == null || !ghn.bat() ? null : ghn.linkTraCuu(ma), buoc);
    }

    /** Hủy được bên GHN: hàng chưa rời cửa hàng. */
    @com.fasterxml.jackson.annotation.JsonProperty("huyDuoc")
    public boolean huyDuoc() {
        return MOI_TAO.equals(trangThai) || "picking".equals(trangThai) || "money_collect_picking".equals(trangThai);
    }

    static long soLanGui(List<LichSuHoaDon> lichSu) {
        return lichSu.stream().filter(l -> GUI.equals(l.getHanhDong())).count();
    }
}
