package com.footstyle.demo.dto;

/**
 * xacNhanCapNhat: khi THÊM mà sản phẩm đã có biến thể cùng màu + trọng lượng + chu vi thì backend trả 409 mã BIEN_THE_DA_TON_TAI;
 * gửi lại với xacNhanCapNhat = true để cập nhật giá bán / số lượng tồn của biến thể đã có thay vì tạo mới.
 *
 * soLuongTonCu: số tồn mà form sửa đang hiện lúc mở. Trong lúc form mở hàng có thể đã bán bớt, nên khi sửa:
 * không đổi ô số lượng thì giữ tồn hiện tại; có đổi mà tồn đã khác soLuongTonCu thì báo 409 để nhập lại. null = ghi thẳng soLuongTon.
 *
 * Thêm / sửa biến thể (san_pham_chi_tiet). Khi sửa: được đổi sản phẩm; trường ma bị bỏ qua (mã không sửa tay, chỉ phần đầu mã đổi theo sản phẩm mới). */
public record BienTheRequest(
        Integer idSanPham,
        Integer idMauSac,
        Integer idTrongLuong,
        Integer idChuVi,
        String ma,
        Long giaBan,
        Integer soLuongTon,
        Boolean xacNhanCapNhat,
        Integer soLuongTonCu) {

    public BienTheRequest(Integer idSanPham, Integer idMauSac, Integer idTrongLuong, Integer idChuVi, String ma, Long giaBan,
                          Integer soLuongTon, Boolean xacNhanCapNhat) {
        this(idSanPham, idMauSac, idTrongLuong, idChuVi, ma, giaBan, soLuongTon, xacNhanCapNhat, null);
    }
}
