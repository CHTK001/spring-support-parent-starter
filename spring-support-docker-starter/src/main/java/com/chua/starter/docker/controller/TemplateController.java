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

@Tag(
   name = "Docker 模板",
   description = "容器模板 CRUD（docker run 配置）"
)
@RestController("dockerTemplateController")
@RequestMapping({"/ms/server/docker/templates"})
public class TemplateController {
   private final TemplateService templateService;

   @Operation(
      summary = "模板列表"
   )
   @GetMapping
   public ReturnResult<List<DockerTemplate>> templates() {
      return ReturnResult.ok(this.templateService.list());
   }

   @Operation(
      summary = "新增或更新模板"
   )
   @PostMapping
   public ReturnResult<DockerTemplate> saveTemplate(@RequestBody DockerTemplate template) {
      try {
         return ReturnResult.ok(this.templateService.save(template));
      } catch (Exception var3) {
         return ReturnResult.error(var3.getMessage());
      }
   }

   @Operation(
      summary = "删除模板"
   )
   @DeleteMapping({"/{id}"})
   public ReturnResult<Boolean> deleteTemplate(@PathVariable String id) {
      try {
         return ReturnResult.ok(this.templateService.delete(id));
      } catch (Exception var3) {
         return ReturnResult.error(var3.getMessage());
      }
   }

   @Generated
   public TemplateController(final TemplateService templateService) {
      this.templateService = templateService;
   }
}
