package com.footstyle.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Đơn nào thuộc chi nhánh nào (không có dòng = chi nhánh chính). Chỉ dùng để lọc danh sách hóa đơn; ghi qua service KhoChiNhanh. */
@Entity
@Table(name = "hoa_don_chi_nhanh")
@Getter
@NoArgsConstructor
public class HoaDonChiNhanh {

    @Id
    @Column(name = "id_hoa_don")
    private Integer idHoaDon;

    @Column(name = "id_chi_nhanh")
    private Integer idChiNhanh;
}
