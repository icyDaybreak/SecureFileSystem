package com.sfs.controller;

import com.sfs.dto.ApiException;
import com.sfs.dto.FilePageView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * P4-① authenticated file-list placeholder.
 *
 * <p>The auth acceptance test asserts that a freshly registered user reaches the
 * file list (TC-R01 step ②), which requires {@code GET /api/files} to exist and
 * answer 200 with the §3.6.3 envelope. P4-① does not own file storage, so the
 * page is empty; P4-② replaces this class body with the real FileService query.
 * Authentication is enforced by the security filter chain, not here.</p>
 */
@RestController
public class FileController {

    private static final int PAGE_SIZE = 20;
    private static final String PAGE_ERROR = "分页参数不合法";

    @GetMapping(value = "/api/files", produces = "application/json;charset=UTF-8")
    public FilePageView list(@RequestParam(required = false) String page,
                             @RequestParam(required = false) String size) {
        int pageNumber = parsePage(page);
        int pageSize = parseSize(size);
        return new FilePageView(List.of(), pageNumber, pageSize, 0, 0);
    }

    private static int parsePage(String page) {
        if (page == null || page.isEmpty()) {
            return 0;
        }
        try {
            int value = Integer.parseInt(page);
            if (value < 0) {
                throw ApiException.badRequest(PAGE_ERROR);
            }
            return value;
        } catch (NumberFormatException invalid) {
            throw ApiException.badRequest(PAGE_ERROR);
        }
    }

    private static int parseSize(String size) {
        if (size == null || size.isEmpty()) {
            return PAGE_SIZE;
        }
        try {
            if (Integer.parseInt(size) != PAGE_SIZE) {
                throw ApiException.badRequest(PAGE_ERROR);
            }
            return PAGE_SIZE;
        } catch (NumberFormatException invalid) {
            throw ApiException.badRequest(PAGE_ERROR);
        }
    }
}
