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
 *  org.springframework.web.bind.annotation.RestController
 */
package com.chua.starter.docker.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.docker.model.DockerTemplate;
import com.chua.starter.docker.service.TemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.Generated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name="Docker \u6a21\u677f", description="\u5bb9\u5668\u6a21\u677f CRUD\uff08docker run \u914d\u7f6e\uff09")
@RestController(value="dockerTemplateController")
@RequestMapping(value={"/ms/server/docker/templates"})
public class TemplateController {
    private final TemplateService templateService;

    @Operation(summary="\u6a21\u677f\u5217\u8868")
    @GetMapping
    public ReturnResult<List<DockerTemplate>> templates() {
        return ReturnResult.ok(this.templateService.list());
    }

    @Operation(summary="\u65b0\u589e\u6216\u66f4\u65b0\u6a21\u677f")
    @PostMapping
    public ReturnResult<DockerTemplate> saveTemplate(@RequestBody DockerTemplate template) {
        try {
            return ReturnResult.ok((Object)this.templateService.save(template));
        }
        catch (Exception e) {
            return ReturnResult.error((String)e.getMessage());
        }
    }

    @Operation(summary="\u5220\u9664\u6a21\u677f")
    @DeleteMapping(value={"/{id}"})
    public ReturnResult<Boolean> deleteTemplate(@PathVariable String id) {
        try {
            return ReturnResult.ok((Object)this.templateService.delete(id));
        }
        catch (Exception e) {
            return ReturnResult.error((String)e.getMessage());
        }
    }

    @Generated
    public TemplateController(TemplateService templateService) {
        this.templateService = templateService;
    }
}

