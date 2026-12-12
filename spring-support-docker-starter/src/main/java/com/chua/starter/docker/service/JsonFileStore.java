/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.fasterxml.jackson.databind.JavaType
 *  com.fasterxml.jackson.databind.ObjectMapper
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 */
package com.chua.starter.docker.service;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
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

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    <T> List<T> readList(Class<T> type) {
        this.lock.lock();
        try {
            if (!Files.exists(this.file, new LinkOption[0])) {
                ArrayList arrayList = new ArrayList();
                return arrayList;
            }
            String text = Files.readString(this.file, StandardCharsets.UTF_8);
            if (text.isBlank()) {
                ArrayList arrayList = new ArrayList();
                return arrayList;
            }
            List list = (List)this.mapper.readValue(text, (JavaType)this.mapper.getTypeFactory().constructCollectionType(List.class, type));
            return list;
        }
        catch (Exception e) {
            log.warn("[docker] \u8bfb\u53d6 {} \u5931\u8d25: {}", (Object)this.file, (Object)e.getMessage());
            ArrayList arrayList = new ArrayList();
            return arrayList;
        }
        finally {
            this.lock.unlock();
        }
    }

    /*
     * Enabled aggressive block sorting
     * Enabled unnecessary exception pruning
     * Enabled aggressive exception aggregation
     */
    void write(Object value) {
        block12: {
            this.lock.lock();
            Path tmp = null;
            try {
                Path dir2332 = this.file.getParent();
                if (dir2332 != null) {
                    Files.createDirectories(dir2332, new FileAttribute[0]);
                }
                tmp = Files.createTempFile(dir2332, this.file.getFileName().toString(), ".tmp", new FileAttribute[0]);
                this.mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), value);
                try {
                    Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                }
                catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING);
                }
                tmp = null;
                if (tmp == null) break block12;
            }
            catch (Exception e) {
                try {
                    log.warn("[docker] \u5199\u5165 {} \u5931\u8d25: {}", (Object)this.file, (Object)e.getMessage());
                    throw new IllegalStateException("\u4fdd\u5b58\u914d\u7f6e\u5931\u8d25: " + e.getMessage(), e);
                }
                catch (Throwable throwable) {
                    if (tmp != null) {
                        try {
                            Files.deleteIfExists(tmp);
                        }
                        catch (Exception exception) {
                            // empty catch block
                        }
                    }
                    this.lock.unlock();
                    throw throwable;
                }
            }
            try {
                Files.deleteIfExists(tmp);
            }
            catch (Exception dir2332) {
                // empty catch block
            }
        }
        this.lock.unlock();
    }
}

