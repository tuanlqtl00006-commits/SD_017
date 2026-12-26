package com.footstyle.demo.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.footstyle.demo.exception.ApiException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Sản phẩm yêu thích theo TÀI KHOẢN khách: đăng nhập máy nào cũng thấy. Không đổi SQL nên lưu ở tệp {@code <app.cai-dat-dir>/yeu-thich.json}
 * như cài đặt cửa hàng (mỗi máy chủ một tệp, không đẩy lên git). Khách chưa đăng nhập vẫn lưu trên trình duyệt, đăng nhập thì gộp vào.
 * Thư báo giảm giá / có hàng lại do {@link YeuThichBaoTin} gửi, chỉ khi khách tự bật.
 */
@Service
public class YeuThichService {

    private static final Logger log = LoggerFactory.getLogger(YeuThichService.class);
    public static final int TOI_DA = 100;

    /** gia, het: lúc khách bấm yêu thích (null nếu không biết). giaThay, hetThay: lần gần nhất máy chủ xem lại, để biết khi nào có thay đổi mới. */
    public record Mon(int id, Long gia, boolean het, Long giaThay, boolean hetThay) {
        Mon thay(Long giaMoi, boolean hetMoi) {
            return new Mon(id, gia, het, giaMoi, hetMoi);
        }
    }

    public record DanhSach(boolean baoMail, List<Mon> ds) {
    }

    public record MonRequest(Integer id, Long gia, Boolean het) {
    }

    private static final DanhSach RONG = new DanhSach(false, List.of());

    private final ObjectMapper json = new ObjectMapper();
    private final Path tep;
    private final Map<Integer, DanhSach> kho = new TreeMap<>();

    public YeuThichService(@Value("${app.cai-dat-dir:cai-dat}") String thuMuc) {
        this.tep = Path.of(thuMuc == null || thuMuc.isBlank() ? "cai-dat" : thuMuc.trim()).resolve("yeu-thich.json");
        if (!Files.isRegularFile(tep)) return;
        try {
            kho.putAll(json.readValue(tep.toFile(), new TypeReference<Map<Integer, DanhSach>>() { }));
        } catch (IOException e) {
            log.warn("Không đọc được {} ({}), danh sách yêu thích bắt đầu lại từ đầu.", tep, e.getMessage());
        }
    }

    public synchronized DanhSach cua(Integer idKhach) {
        return kho.getOrDefault(idKhach, RONG);
    }

    synchronized Map<Integer, DanhSach> tatCa() {
        return new TreeMap<>(kho);
    }

    /** Thêm lên đầu danh sách; đã có thì giữ nguyên mốc giá cũ. */
    public DanhSach them(Integer idKhach, MonRequest m) {
        return gop(idKhach, m == null ? List.of() : List.of(m));
    }

    /** Gộp các món đang lưu trên trình duyệt vào tài khoản (món mới nhất đứng trước). */
    public synchronized DanhSach gop(Integer idKhach, List<MonRequest> ds) {
        DanhSach cu = cua(idKhach);
        List<Mon> kq = new ArrayList<>();
        for (MonRequest m : ds == null ? List.<MonRequest>of() : ds) {
            if (m == null || m.id() == null || m.id() <= 0) throw ApiException.badRequest("Sản phẩm không hợp lệ.");
            if (co(cu.ds(), m.id()) || co(kq, m.id())) continue;
            Long gia = m.gia() == null || m.gia() <= 0 ? null : m.gia();
            boolean het = Boolean.TRUE.equals(m.het());
            kq.add(new Mon(m.id(), gia, het, gia, het));
        }
        if (kq.isEmpty()) return cu;
        kq.addAll(cu.ds());
        return luu(idKhach, new DanhSach(cu.baoMail(), List.copyOf(kq.subList(0, Math.min(kq.size(), TOI_DA)))));
    }

    public synchronized DanhSach bo(Integer idKhach, int id) {
        DanhSach cu = cua(idKhach);
        if (!co(cu.ds(), id)) return cu;
        return luu(idKhach, new DanhSach(cu.baoMail(), cu.ds().stream().filter(m -> m.id() != id).toList()));
    }

    public synchronized DanhSach datBaoMail(Integer idKhach, boolean bat) {
        DanhSach cu = cua(idKhach);
        return cu.baoMail() == bat ? cu : luu(idKhach, new DanhSach(bat, cu.ds()));
    }

    /** Ghi lại giá / tồn vừa xem; món khách bỏ trong lúc đang xem thì thôi, không thêm lại. */
    synchronized void ghiDaThay(Integer idKhach, Map<Integer, Mon> moi) {
        DanhSach cu = cua(idKhach);
        List<Mon> ds = cu.ds().stream().map(m -> {
            Mon x = moi.get(m.id());
            return x == null ? m : m.thay(x.giaThay(), x.hetThay());
        }).toList();
        if (!ds.equals(cu.ds())) luu(idKhach, new DanhSach(cu.baoMail(), ds));
    }

    private static boolean co(List<Mon> ds, int id) {
        return ds.stream().anyMatch(m -> m.id() == id);
    }

    /** Ghi tệp trước rồi mới nhận vào bộ nhớ: ghi không được thì báo lỗi, khách không tưởng nhầm là đã lưu. */
    private DanhSach luu(Integer idKhach, DanhSach moi) {
        Map<Integer, DanhSach> ban = new TreeMap<>(kho);
        if (moi.ds().isEmpty() && !moi.baoMail()) ban.remove(idKhach);
        else ban.put(idKhach, moi);
        try {
            if (tep.getParent() != null) Files.createDirectories(tep.getParent());
            Path tam = tep.resolveSibling(tep.getFileName() + ".tmp");
            json.writeValue(tam.toFile(), ban);
            Files.move(tam, tep, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            log.warn("Không ghi được {}: {}", tep, e.getMessage());
            throw new ApiException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR, "Chưa lưu được danh sách yêu thích, bạn thử lại sau.");
        }
        kho.clear();
        kho.putAll(ban);
        return moi;
    }
}
