/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.chua.common.support.lang.code.ReturnResult
 *  io.swagger.v3.oas.annotations.Operation
 *  io.swagger.v3.oas.annotations.tags.Tag
 *  lombok.Generated
 *  org.springframework.web.bind.annotation.DeleteMapping
 *  org.springframework.web.bind.annotation.GetMapping
 *  org.springframework.web.bind.annotation.PathVariable
 *  org.springframework.web.bind.annotation.PostMapping
 *  org.springframework.web.bind.annotation.RequestBody
 *  org.springframework.web.bind.annotation.RequestMapping
 *  org.springframework.web.bind.annotation.RequestParam
 *  org.springframework.web.bind.annotation.RestController
 */
package com.chua.starter.docker.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.docker.service.RegistryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import lombok.Generated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name="Docker \u955c\u50cf\u5e93", description="\u955c\u50cf\u5e93 CRUD / \u8fde\u901a\u6027\u6d4b\u8bd5 / \u5728\u7ebf\u68c0\u7d22 / \u6807\u7b7e")
@RestController
@RequestMapping(value={"/ms/server/docker"})
public class RegistryController {
    private final RegistryService registryService;

    @Operation(summary="\u955c\u50cf\u5e93\u5217\u8868")
    @GetMapping(value={"/registries"})
    public ReturnResult<List<Map<String, Object>>> registries() {
        return ReturnResult.ok(this.registryService.list());
    }

    @Operation(summary="\u65b0\u589e\u6216\u66f4\u65b0\u955c\u50cf\u5e93")
    @PostMapping(value={"/registries"})
    public ReturnResult<Map<String, Object>> saveRegistry(@RequestBody Map<String, Object> body) {
        try {
            return ReturnResult.ok(this.registryService.save(body));
        }
        catch (Exception e) {
            return ReturnResult.error((String)e.getMessage());
        }
    }

    @Operation(summary="\u5220\u9664\u955c\u50cf\u5e93")
    @DeleteMapping(value={"/registries/{id}"})
    public ReturnResult<Boolean> deleteRegistry(@PathVariable String id) {
        try {
            return ReturnResult.ok((Object)this.registryService.delete(id));
        }
        catch (Exception e) {
            return ReturnResult.error((String)e.getMessage());
        }
    }

    @Operation(summary="\u6d4b\u8bd5\u955c\u50cf\u5e93\u8fde\u901a\u6027")
    @PostMapping(value={"/registries/{id}/test"})
    public ReturnResult<Map<String, Object>> testRegistry(@PathVariable String id) {
        return ReturnResult.ok(this.registryService.test(id));
    }

    @Operation(summary="\u955c\u50cf\u5e93\u7c7b\u578b\u5217\u8868")
    @GetMapping(value={"/registries/types"})
    public ReturnResult<List<Map<String, String>>> registryTypes() {
        return ReturnResult.ok(this.registryService.types());
    }

    @Operation(summary="\u955c\u50cf\u6807\u7b7e\u5217\u8868")
    @GetMapping(value={"/registries/{id}/tags"})
    public ReturnResult<List<String>> tags(@PathVariable String id, @RequestParam String image) {
        try {
            return ReturnResult.ok(this.registryService.tags(id, image));
        }
        catch (Exception e) {
            return ReturnResult.error((String)e.getMessage());
        }
    }

    @Operation(summary="\u5728\u7ebf\u68c0\u7d22\u955c\u50cf")
    @GetMapping(value={"/images/search"})
    public ReturnResult<List<Map<String, Object>>> search(@RequestParam(required=false) String keyword, @RequestParam(required=false) String registryId, @RequestParam(required=false) Integer limit) {
        try {
            return ReturnResult.ok(this.registryService.search(keyword, registryId, limit));
        }
        catch (Exception e) {
            return ReturnResult.error((String)e.getMessage());
        }
    }

    @Generated
    public RegistryController(RegistryService registryService) {
        this.registryService = registryService;
    }
}

