package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.TestDTO;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.service.interfaces.ITestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

/**
 * Testing
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code TestController}
 * @date 2025/3/10 16:19
 */
@Tag(name = "Test Controller", description = "Server Testing API")
@RestController
@Profile("dev")
@RequestMapping
public class TestController {

    @Resource
    private ITestService testService;

    /**
     * GET 测试接口
     *
     * @return 测试结果
     */
    @Operation(
            summary = "GET Test",
            description = "Test GET Request",
            hidden = true)
    @GetMapping(value = {"/api/", "/api"})
    public ResultVO<TestDTO> testGet() {
        TestDTO testDTO = testService.testGet();
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "success getting", testDTO);
    }

    /**
     * POST 测试接口
     *
     * @return 测试结果
     */
    @Operation(
            summary = "POST Test",
            description = "Test POST Request",
            hidden = true)
    @PostMapping(value = {"/api/", "/api"})
    public ResultVO<TestDTO> testPost() {
        TestDTO testDTO = testService.testPost();
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "success posting", testDTO);
    }

    /**
     * PUT 测试接口
     *
     * @return 测试结果
     */
    @Operation(
            summary = "PUT Test",
            description = "Test PUT Request",
            hidden = true)
    @PutMapping(value = {"/api/", "/api"})
    public ResultVO<TestDTO> testPut() {
        TestDTO testDTO = testService.testPut();
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "success putting", testDTO);
    }

    /**
     * DELETE 测试接口
     *
     * @return 测试结果
     */
    @Operation(
            summary = "DELETE Test",
            description = "Test DELETE Request",
            hidden = true)
    @DeleteMapping(value = {"/api/", "/api"})
    public ResultVO<TestDTO> testDelete() {
        TestDTO testDTO = testService.testDelete();
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "success deleting", testDTO);
    }

    /**
     * PATCH 测试接口
     *
     * @return 测试结果
     */
    @Operation(summary = "PATCH Test",
            description = "Test PATCH Request",
            hidden = true)
    @PatchMapping(value = {"/api/", "/api"})
    public ResultVO<TestDTO> testPatch() {
        TestDTO testDTO = testService.testPatch();
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(),
                "success patching",
                testDTO);
    }

}
