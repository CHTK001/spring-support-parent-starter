package com.chua.starter.common.support.channel;

import com.chua.common.support.spi.ServiceProvider;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Portal test for the neutral keyless channel contracts {@link KeylessMediaChannel} and
 * {@link KeylessChatChannel}: the free-channel catalogue only reads these facts.
 */
class KeylessChannelTest {

    private static final String[] MEDIA = {
            "image-pollinations", "image-duckduckgo", "video-doubao", "video-qwen"
    };
    private static final String[] CHAT = {"chat-duckduckgo", "chat-pollinations", "chat-custom"};

    private static ServiceProvider<KeylessMediaChannel> mediaSpi() {
        return ServiceProvider.of(KeylessMediaChannel.class);
    }

    private static ServiceProvider<KeylessChatChannel> chatSpi() {
        return ServiceProvider.of(KeylessChatChannel.class);
    }

    @Test
    void mediaRegistryListsEveryKeylessMediaChannel() {
        for (String alias : MEDIA) {
            assertTrue(mediaSpi().getExtensions().contains(alias.toUpperCase()),
                    "missing media channel alias: " + alias);
        }
    }

    @Test
    void mediaChannelsDeclareIdentityAndTasks() {
        Set<String> ids = new HashSet<>();
        for (String alias : MEDIA) {
            KeylessMediaChannel channel = mediaSpi().getExtension(alias);
            assertNotNull(channel, "media channel not resolvable: " + alias);
            assertEquals(alias, channel.channel());
            assertNotNull(channel.displayName());
            assertFalse(channel.displayName().isBlank());
            List<String> tasks = channel.tasks();
            assertNotNull(tasks);
            assertFalse(tasks.isEmpty(), alias + " declares no task");
            ids.add(channel.channel());
        }
        assertEquals(MEDIA.length, ids.size(), "media channel identifiers must be unique");
    }

    @Test
    void declaresTaskMatchesDeclaredTask() {
        KeylessMediaChannel image = mediaSpi().getExtension("image-pollinations");
        assertTrue(KeylessMediaChannel.declaresTask(image, "image_generation"));
        assertTrue(KeylessMediaChannel.declaresTask(image, "IMAGE_GENERATION"));
        assertFalse(KeylessMediaChannel.declaresTask(image, "video_generation"));
        assertFalse(KeylessMediaChannel.declaresTask(null, "image_generation"));
        assertFalse(KeylessMediaChannel.declaresTask(image));
    }

    @Test
    void pollinationsImageExposesStaticModelCatalogue() {
        KeylessMediaChannel channel = mediaSpi().getExtension("image-pollinations");
        List<Map<String, Object>> models = channel.listModels();
        assertNotNull(models);
        assertEquals(6, models.size(), "Pollinations image channel ships six built-in models");
        assertEquals("flux", models.get(0).get("id"));
        for (Map<String, Object> model : models) {
            assertNotNull(model.get("id"));
        }
    }

    @Test
    void chatRegistryListsEveryKeylessChatChannel() {
        for (String alias : CHAT) {
            assertTrue(chatSpi().getExtensions().contains(alias.toUpperCase()),
                    "missing chat channel alias: " + alias);
        }
    }

    @Test
    void chatChannelsDeclareIdentityExtensionAndOrder() {
        Set<String> ids = new HashSet<>();
        Set<Integer> priorities = new HashSet<>();
        for (String alias : CHAT) {
            KeylessChatChannel channel = chatSpi().getExtension(alias);
            assertNotNull(channel, "chat channel not resolvable: " + alias);
            assertEquals(alias, channel.channel());
            assertNotNull(channel.extension());
            assertFalse(channel.extension().isBlank(), "blank extension for " + alias);
            assertNotNull(channel.displayName());
            assertFalse(channel.displayName().isBlank());
            ids.add(channel.channel());
            priorities.add(channel.priority());
        }
        assertEquals(CHAT.length, ids.size(), "chat channel identifiers must be unique");
        assertEquals(CHAT.length, priorities.size(), "chat channel priorities must be distinct");
    }

    @Test
    void customChatChannelHasNoBuiltInModels() {
        KeylessChatChannel custom = chatSpi().getExtension("chat-custom");
        assertEquals("custom", custom.extension());
        assertTrue(custom.listModels().isEmpty(),
                "custom provider must not fabricate a built-in model catalogue");
    }
}
