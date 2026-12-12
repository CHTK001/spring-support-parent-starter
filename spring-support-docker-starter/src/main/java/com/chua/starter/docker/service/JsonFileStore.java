package com.chua.starter.docker.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class JsonFileStore {
   @Generated
   private static final Logger log = LoggerFactory.getLogger(JsonFileStore.class);
   private final Path file;
   private final ObjectMapper mapper;
   final ReentrantLock lock = new ReentrantLock();

   JsonFileStore(Path file, ObjectMapper mapper) {
      this.file = file;
      this.mapper = mapper;
   }

   <T> List<T> readList(Class<T> type) {
      this.lock.lock();

      ArrayList var10;
      try {
         if (!Files.exists(this.file)) {
            return new ArrayList<>();
         }

         String text = Files.readString(this.file, StandardCharsets.UTF_8);
         if (!text.isBlank()) {
            return (List<T>)this.mapper.readValue(text, this.mapper.getTypeFactory().constructCollectionType(List.class, type));
         }

         var10 = new ArrayList();
      } catch (Exception var7) {
         log.warn("[docker] 读取 {} 失败: {}", this.file, var7.getMessage());
         return new ArrayList<>();
      } finally {
         this.lock.unlock();
      }

      return var10;
   }

   void write(Object value) {
      this.lock.lock();
      Path tmp = null;

      try {
         Path dir = this.file.getParent();
         if (dir != null) {
            Files.createDirectories(dir);
         }

         tmp = Files.createTempFile(dir, this.file.getFileName().toString(), ".tmp");
         this.mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), value);

         try {
            Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException var13) {
            Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING);
         }

         tmp = null;
      } catch (Exception var14) {
         log.warn("[docker] 写入 {} 失败: {}", this.file, var14.getMessage());
         throw new IllegalStateException("保存配置失败: " + var14.getMessage(), var14);
      } finally {
         if (tmp != null) {
            try {
               Files.deleteIfExists(tmp);
            } catch (Exception var12) {
            }
         }

         this.lock.unlock();
      }
   }
}
