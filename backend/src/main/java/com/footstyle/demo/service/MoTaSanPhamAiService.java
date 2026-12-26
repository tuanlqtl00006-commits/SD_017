package com.footstyle.demo.service;

import com.footstyle.demo.exception.ApiException;
import com.footstyle.demo.service.TroLyClaude.Luot;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Nhờ Claude viết nháp mô tả sản phẩm từ các thuộc tính đang chọn trên form (chỉ quản lý). Không tự lưu: quản lý đọc, sửa rồi mới bấm lưu.
 * Bản nháp có con số không nằm trong thông tin đã nhập (vd tự thêm lực căng, trọng lượng) thì bỏ, để mô tả không có thông số bịa.
 */
@Service
@RequiredArgsConstructor
public class MoTaSanPhamAiService {

    static final int DO_DAI_MOI_O = 300;

    static final String HUONG_DAN = """
            Bạn viết mô tả sản phẩm tiếng Việt cho trang web của một cửa hàng cầu lông. Người đọc là khách đang phân vân có nên mua không.

            Viết một đoạn 3 đến 5 câu, văn xuôi, không Markdown, không tiêu đề. Nói sản phẩm là gì, các đặc điểm đã cho có ý nghĩa thế nào \
            khi chơi, và hợp với ai. Giải thích được theo kiến thức cầu lông chung, vd vợt nặng đầu thường thiên về tấn công.

            Chỉ dùng thông tin được cho. Không thêm thông số, công nghệ, giải thưởng, vận động viên sử dụng, bảo hành hay cam kết nào không có trong \
            thông tin; những điều đó sai thì cửa hàng phải chịu trách nhiệm với khách. Không nhắc giá và khuyến mãi vì chúng thay đổi. \
            Tránh lời quảng cáo chung chung như "số một", "tốt nhất".""";

    public record YeuCau(String ten, String danhMuc, String thuongHieu, String xuatXu, String chatLieu, String doCung, String diemCanBang) {
    }

    public record MoTa(String moTa) {
    }

    private final TroLyClaude claude;

    public MoTa viet(YeuCau yc) {
        if (!claude.bat()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa có khóa Claude API nên chưa dùng được AI viết mô tả.");
        if (yc == null || trong(yc.ten()) || trong(yc.danhMuc())) throw ApiException.badRequest("Nhập tên và chọn danh mục sản phẩm trước.");
        String thongTin = thongTin(yc);
        String kq = claude.hoi(MoTa.class, HUONG_DAN, List.of(new Luot(true, thongTin))).map(MoTa::moTa).orElse("");
        kq = kq == null ? "" : kq.replace("**", "").trim();
        if (kq.isEmpty()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI chưa viết được lúc này, bạn thử lại sau hoặc tự nhập mô tả.");
        if (!so(thongTin).containsAll(so(kq))) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Bản nháp của AI có con số không nằm trong thông tin sản phẩm nên đã bỏ. Bạn bấm viết lại hoặc tự nhập.");
        }
        return new MoTa(kq);
    }

    static String thongTin(YeuCau yc) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("Tên sản phẩm", yc.ten());
        m.put("Danh mục", yc.danhMuc());
        m.put("Thương hiệu", yc.thuongHieu());
        m.put("Xuất xứ", yc.xuatXu());
        m.put("Chất liệu", yc.chatLieu());
        m.put("Độ cứng thân", yc.doCung());
        m.put("Điểm cân bằng", yc.diemCanBang());
        StringBuilder sb = new StringBuilder();
        m.forEach((k, v) -> {
            if (trong(v) || "Không áp dụng".equalsIgnoreCase(v.trim())) return;
            String s = v.trim().replaceAll("\\s+", " ");
            sb.append(k).append(": ").append(s, 0, Math.min(s.length(), DO_DAI_MOI_O)).append('\n');
        });
        return sb.toString().trim();
    }

    private static final Pattern SO = Pattern.compile("\\d+");

    static Set<String> so(String s) {
        Set<String> kq = new HashSet<>();
        Matcher m = SO.matcher(s);
        while (m.find()) kq.add(m.group());
        return kq;
    }

    private static boolean trong(String s) {
        return s == null || s.isBlank();
    }
}
