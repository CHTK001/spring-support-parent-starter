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

@Tag(
   name = "Docker 镜像库",
   description = "镜像库 CRUD / 连通性测试 / 在线检索 / 标签"
)
@RestController
@RequestMapping({"/ms/server/docker"})
public class RegistryController {
   private final RegistryService registryService;

   @Operation(
      summary = "镜像库列表"
   )
   @GetMapping({"/registries"})
   public ReturnResult<List<Map<String, Object>>> registries() {
      return ReturnResult.ok(this.registryService.list());
   }

   @Operation(
      summary = "新增或更新镜像库"
   )
   @PostMapping({"/registries"})
   public ReturnResult<Map<String, Object>> saveRegistry(@RequestBody Map<String, Object> body) {
      try {
         return ReturnResult.ok(this.registryService.save(body));
      } catch (Exception var3) {
         return ReturnResult.error(var3.getMessage());
      }
   }

   @Operation(
      summary = "删除镜像库"
   )
   @DeleteMapping({"/registries/{id}"})
   public ReturnResult<Boolean> deleteRegistry(@PathVariable String id) {
      try {
         return ReturnResult.ok(this.registryService.delete(id));
      } catch (Exception var3) {
         return ReturnResult.error(var3.getMessage());
      }
   }

   @Operation(
      summary = "测试镜像库连通性"
   )
   @PostMapping({"/registries/{id}/test"})
   public ReturnResult<Map<String, Object>> testRegistry(@PathVariable String id) {
      return ReturnResult.ok(this.registryService.test(id));
   }

   @Operation(
      summary = "镜像库类型列表"
   )
   @GetMapping({"/registries/types"})
   public ReturnResult<List<Map<String, String>>> registryTypes() {
      return ReturnResult.ok(this.registryService.types());
   }

   @Operation(
      summary = "镜像标签列表"
   )
   @GetMapping({"/registries/{id}/tags"})
   public ReturnResult<List<String>> tags(@PathVariable String id, @RequestParam String image) {
      try {
         return ReturnResult.ok(this.registryService.tags(id, image));
      } catch (Exception var4) {
         return ReturnResult.error(var4.getMessage());
      }
   }

   @Operation(
      summary = "在线检索镜像"
   )
   @GetMapping({"/images/search"})
   public ReturnResult<List<Map<String, Object>>> search(
      @RequestParam(required = false) String keyword, @RequestParam(required = false) String registryId, @RequestParam(required = false) Integer limit
   ) {
      try {
         return ReturnResult.ok(this.registryService.search(keyword, registryId, limit));
      } catch (Exception var5) {
         return ReturnResult.error(var5.getMessage());
      }
   }

   @Generated
   public RegistryController(final RegistryService registryService) {
      this.registryService = registryService;
   }
}
