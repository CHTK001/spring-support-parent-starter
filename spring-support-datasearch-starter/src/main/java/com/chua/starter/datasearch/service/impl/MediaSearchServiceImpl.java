package com.chua.starter.datasearch.service.impl;

import com.chua.common.support.datasearch.music.model.MusicSearchResult;
import com.chua.common.support.datasearch.music.model.MusicTrackSummary;
import com.chua.common.support.datasearch.music.spi.MusicSourceProvider;
import com.chua.common.support.network.client.ClientResponse;
import com.chua.common.support.network.client.HttpClientFactory;
import com.chua.common.support.utils.StringUtils;
import com.chua.starter.datasearch.pojo.media.MediaItemVO;
import com.chua.starter.datasearch.pojo.media.MediaSearchVO;
import com.chua.starter.datasearch.service.MediaSearchService;
import com.chua.starter.datasearch.support.SpiProviders;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 无 Key 影音检索服务实现。
 *
 * <p>三个来源全部是免费公开接口：</p>
 * <ul>
 *   <li><b>music</b>：优先复用 utils 层已有 {@link MusicSourceProvider} SPI（网易云 / QQ 音乐），
 *       逐个取第一个返回非空歌曲列表的实现；SPI 无结果时回落 iTunes Search API（无需 Key）。</li>
 *   <li><b>movie</b>：豆瓣公开建议接口 {@code /j/subject_suggest}（无需 Key，中文/英文片名均可），
 *       只取 {@code type=movie} 条目；iTunes {@code media=movie} 作为备选（当前上游恒返回 0 条，
 *       如实回空并附原因，不伪造电影数据，也不改用需要 API Key 的 TMDB）。</li>
 *   <li><b>tv</b>：TVmaze {@code /search/shows}（无需 Key，含评分与海报）。</li>
 * </ul>
 *
 * <p>上游异常只记 WARN 并返回空结果 + 可读原因，绝不把三方故障变成 500。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@Slf4j
@Service
public class MediaSearchServiceImpl implements MediaSearchService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String ITUNES_SEARCH = "https://itunes.apple.com/search";

    private static final String DOUBAN_SUGGEST = "https://movie.douban.com/j/subject_suggest";

    private static final String TVMAZE_SEARCH = "https://api.tvmaze.com/search/shows";

    private static final String DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131 Safari/537.36";

    private static final int DEFAULT_LIMIT = 20;

    private static final int MAX_LIMIT = 50;

    private static final long TIMEOUT_MILLIS = 12_000L;

    @Override
    public MediaSearchVO search(String category, String keyword, int limit, String country) {
        String normalizedCategory = category == null ? "" : category.trim().toLowerCase();
        String query = keyword == null ? "" : keyword.trim();
        int size = limit <= 0 ? DEFAULT_LIMIT : Math.min(limit, MAX_LIMIT);
        return switch (normalizedCategory) {
            case "music" -> searchMusic(query, size, country);
            case "movie" -> searchMovie(query, size, country);
            case "tv" -> searchTvmaze(query, size);
            default -> new MediaSearchVO(null, normalizedCategory, query, 0L, List.of(),
                    "不支持的影音分类，仅支持 music / movie / tv");
        };
    }

    /**
     * 音乐检索：优先现有 SPI，未命中再回落 iTunes。
     */
    private MediaSearchVO searchMusic(String keyword, int limit, String country) {
        if (keyword.isEmpty()) {
            return new MediaSearchVO("音乐音源", "music", keyword, 0L, List.of(), null);
        }
        List<MusicSourceProvider> providers = SpiProviders.list(MusicSourceProvider.class);
        for (MusicSourceProvider provider : providers) {
            try {
                MusicSearchResult result = provider.search(keyword, 1, limit);
                if (result != null && result.getTracks() != null && !result.getTracks().isEmpty()) {
                    List<MediaItemVO> items = new ArrayList<>(result.getTracks().size());
                    for (MusicTrackSummary track : result.getTracks()) {
                        items.add(new MediaItemVO(track.getTrackId(), track.getTitle(), track.getArtist(),
                                track.getAlbum(), null, null,
                                track.getDurationSeconds() == null ? null : track.getDurationSeconds() * 1000L,
                                null, track.getCoverUrl(), null, null, null, null, null));
                    }
                    String source = provider.getSource() == null ? provider.getClass().getSimpleName()
                            : provider.getSource().getName();
                    long total = result.getTotal() == null ? items.size() : result.getTotal();
                    return new MediaSearchVO(source, "music", keyword, total, items, null);
                }
            } catch (Exception e) {
                log.warn("[media] 音乐 SPI 取数失败: provider={}, msg={}",
                        provider.getClass().getSimpleName(), e.getMessage());
            }
        }
        return searchItunes(keyword, limit, country, "music");
    }

    /**
     * 电影检索：豆瓣公开建议接口优先，无结果时回落 iTunes 并如实回传原因。
     */
    private MediaSearchVO searchMovie(String keyword, int limit, String country) {
        if (keyword.isEmpty()) {
            return new MediaSearchVO("豆瓣电影", "movie", keyword, 0L, List.of(), null);
        }
        String url = DOUBAN_SUGGEST + "?q=" + urlEncode(keyword);
        try {
            ClientResponse response = HttpClientFactory.of(url)
                    .header("User-Agent", DEFAULT_USER_AGENT)
                    .connectTimeout(TIMEOUT_MILLIS)
                    .readTimeout(TIMEOUT_MILLIS)
                    .get();
            if (response.getStatusCode() == 200) {
                JsonNode root = MAPPER.readTree(response.getBodyString());
                List<MediaItemVO> items = new ArrayList<>();
                if (root.isArray()) {
                    for (JsonNode row : root) {
                        if (!"movie".equalsIgnoreCase(text(row.path("type")))) {
                            continue;
                        }
                        String id = text(row.path("id"));
                        String title = text(row.path("title"));
                        String year = text(row.path("year"));
                        items.add(new MediaItemVO(id, title, null, null, null, year,
                                null, null, text(row.path("img")), null,
                                text(row.path("url")), null, null, null));
                        if (items.size() >= limit) {
                            break;
                        }
                    }
                }
                if (!items.isEmpty()) {
                    return new MediaSearchVO("豆瓣电影", "movie", keyword, (long) items.size(), items, null);
                }
            } else {
                log.warn("[media] 豆瓣建议接口响应 HTTP {}", response.getStatusCode());
            }
        } catch (Exception e) {
            log.warn("[media] 豆瓣电影检索失败: keyword={}, msg={}", keyword, e.getMessage());
        }
        return searchItunes(keyword, limit, country, "movie");
    }

    /**
     * iTunes Search API（音乐 / 电影备选）。
     */
    private MediaSearchVO searchItunes(String keyword, int limit, String country, String media) {
        if (keyword.isEmpty()) {
            return new MediaSearchVO("iTunes", media, keyword, 0L, List.of(), null);
        }
        String store = StringUtils.isBlank(country) ? "CN" : country.trim().toUpperCase();
        String url = ITUNES_SEARCH + "?term=" + urlEncode(keyword)
                + "&media=" + media + "&limit=" + limit + "&country=" + urlEncode(store);
        try {
            ClientResponse response = HttpClientFactory.of(url)
                    .header("User-Agent", DEFAULT_USER_AGENT)
                    .connectTimeout(TIMEOUT_MILLIS)
                    .readTimeout(TIMEOUT_MILLIS)
                    .get();
            if (response.getStatusCode() != 200) {
                return new MediaSearchVO("iTunes", media, keyword, 0L, List.of(),
                        "iTunes 上游响应 HTTP " + response.getStatusCode());
            }
            JsonNode root = MAPPER.readTree(response.getBodyString());
            JsonNode results = root.path("results");
            List<MediaItemVO> items = new ArrayList<>();
            if (results.isArray()) {
                for (JsonNode row : results) {
                    String id = text(row.path("trackId"));
                    String title = text(row.path("trackName"));
                    String artist = text(row.path("artistName"));
                    String album = text(row.path("collectionName"));
                    String genre = text(row.path("primaryGenreName"));
                    String releaseDate = text(row.path("releaseDate"));
                    Long duration = row.path("trackTimeMillis").isNumber()
                            ? row.path("trackTimeMillis").asLong() : null;
                    Double price = row.path("trackPrice").isNumber()
                            ? row.path("trackPrice").asDouble() : null;
                    String currency = text(row.path("currency"));
                    items.add(new MediaItemVO(id, title, artist, album, genre, releaseDate,
                            duration, null, text(row.path("artworkUrl100")),
                            text(row.path("previewUrl")), text(row.path("trackViewUrl")),
                            price, currency, null));
                }
            }
            long total = root.path("resultCount").isNumber() ? root.path("resultCount").asLong() : items.size();
            String reason = "movie".equals(media) && items.isEmpty()
                    ? "iTunes 电影域当前返回 0 条；免费无 Key 电影数据源暂不可用" : null;
            return new MediaSearchVO("iTunes", media, keyword, total, items, reason);
        } catch (Exception e) {
            log.warn("[media] iTunes 检索失败: media={}, keyword={}, msg={}", media, keyword, e.getMessage());
            return new MediaSearchVO("iTunes", media, keyword, 0L, List.of(),
                    "iTunes 检索失败：" + e.getMessage());
        }
    }

    /**
     * TVmaze 剧集检索。
     */
    private MediaSearchVO searchTvmaze(String keyword, int limit) {
        if (keyword.isEmpty()) {
            return new MediaSearchVO("TVmaze", "tv", keyword, 0L, List.of(), null);
        }
        String url = TVMAZE_SEARCH + "?q=" + urlEncode(keyword);
        try {
            ClientResponse response = HttpClientFactory.of(url)
                    .header("User-Agent", DEFAULT_USER_AGENT)
                    .connectTimeout(TIMEOUT_MILLIS)
                    .readTimeout(TIMEOUT_MILLIS)
                    .get();
            if (response.getStatusCode() != 200) {
                return new MediaSearchVO("TVmaze", "tv", keyword, 0L, List.of(),
                        "TVmaze 上游响应 HTTP " + response.getStatusCode());
            }
            JsonNode root = MAPPER.readTree(response.getBodyString());
            List<MediaItemVO> items = new ArrayList<>();
            if (root.isArray()) {
                for (JsonNode hit : root) {
                    JsonNode show = hit.path("show");
                    if (show.isMissingNode() || show.isNull()) {
                        continue;
                    }
                    JsonNode image = show.path("image");
                    JsonNode rating = show.path("rating");
                    JsonNode network = show.path("network");
                    String genres = show.path("genres").isArray()
                            ? join(show.path("genres"), " / ") : null;
                    items.add(new MediaItemVO(text(show.path("id")), text(show.path("name")),
                            text(network.path("name")), text(show.path("language")), genres,
                            text(show.path("premiered")), null,
                            rating.path("average").isNumber() ? rating.path("average").asDouble() : null,
                            text(image.path("medium")), null, text(show.path("url")),
                            null, null, stripHtml(text(show.path("summary")))));
                    if (items.size() >= limit) {
                        break;
                    }
                }
            }
            return new MediaSearchVO("TVmaze", "tv", keyword, (long) items.size(), items, null);
        } catch (Exception e) {
            log.warn("[media] TVmaze 检索失败: keyword={}, msg={}", keyword, e.getMessage());
            return new MediaSearchVO("TVmaze", "tv", keyword, 0L, List.of(),
                    "TVmaze 检索失败：" + e.getMessage());
        }
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String text(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String value = node.asText();
        return value.isEmpty() ? null : value;
    }

    private static String join(JsonNode array, String delimiter) {
        List<String> parts = new ArrayList<>();
        for (JsonNode item : array) {
            String value = text(item);
            if (value != null) {
                parts.add(value);
            }
        }
        return parts.isEmpty() ? null : String.join(delimiter, parts);
    }

    private static String stripHtml(String value) {
        return value == null ? null : value.replaceAll("<[^>]*>", "").trim();
    }
}
