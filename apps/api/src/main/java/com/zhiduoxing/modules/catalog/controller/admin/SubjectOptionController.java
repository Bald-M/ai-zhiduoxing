package com.zhiduoxing.modules.catalog.controller.admin;

import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.modules.catalog.dto.SubjectOption;
import com.zhiduoxing.modules.catalog.service.SubjectStageService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 学科相关的下拉选项（API 设计 5.12）：只需登录，不校验权限点（API 设计 2.4 第 4 条）。 */
@RestController
@RequestMapping("/api/admin/options")
public class SubjectOptionController {

    private final SubjectStageService subjectStageService;

    public SubjectOptionController(SubjectStageService subjectStageService) {
        this.subjectStageService = subjectStageService;
    }

    /** ADM-86 学科及其阶段，含停用学科。 */
    @GetMapping("/subjects")
    public ApiResponse<List<SubjectOption>> subjects() {
        return ApiResponse.ok(subjectStageService.options());
    }
}
