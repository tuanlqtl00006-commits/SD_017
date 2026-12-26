package com.footstyle.demo.controller;

import com.footstyle.demo.service.MoTaSanPhamAiService;
import com.footstyle.demo.service.TroLyClaude;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Trạng thái Claude API và AI viết mô tả sản phẩm (chỉ quản lý: /api/ai không nằm trong danh sách của nhân viên ở PhanQuyen). */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {

    private final TroLyClaude claude;
    private final MoTaSanPhamAiService moTa;

    @GetMapping("/trang-thai")
    public TroLyClaude.TrangThai trangThai() {
        return claude.trangThai();
    }

    @PostMapping("/thu")
    public TroLyClaude.TrangThai thu() {
        return claude.thu();
    }

    @PostMapping("/mo-ta-san-pham")
    public MoTaSanPhamAiService.MoTa moTaSanPham(@RequestBody(required = false) MoTaSanPhamAiService.YeuCau yc) {
        return moTa.viet(yc);
    }
}
