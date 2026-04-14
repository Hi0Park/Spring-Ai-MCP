package com.example.sprian.poke;

import com.example.sprian.poke.cache.InMemoryTtlCache;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class PokeMcpService {
    private final PokeAPIs pokeAPIs;

    // Redis 미구축: 당장은 메모리 캐시로 PokéAPI 호출량을 줄인다.
    // - pokemon/{name} 상세 응답 캐시
    // - type/ability 응답은 현재는 직접 캐시하지 않음(필요하면 동일 패턴으로 확장 가능)
    private static final InMemoryTtlCache<String, JsonNode> POKEMON_DETAIL_CACHE =
            new InMemoryTtlCache<>(Clock.systemUTC(), 10 * 60 * 1000L, 2000); // TTL 10분, 최대 2000개

    private static final InMemoryTtlCache<String, JsonNode> POKEMON_SPECIES_CACHE =
            new InMemoryTtlCache<>(Clock.systemUTC(), 30 * 60 * 1000L, 2000); // TTL 30분, 최대 2000개

    @McpTool(
            name = "get_pokemon",
            description = "PokéAPI에서 포켓몬을 이름 또는 ID로 조회해 핵심 정보를 요약해서 제공함. (예: ditto, 25)"
    )
    public String getPokemon(
            @McpToolParam(description = "포켓몬 이름 또는 ID (예: ditto, pikachu, 25)", required = true) String nameOrId
    ) {
        try {
            var response = pokeAPIs.getPokemon(normalize(nameOrId)).execute();
            if (!response.isSuccessful() || response.body() == null) {
                return String.format("포켓몬 조회 실패: nameOrId=%s (HTTP %d)", nameOrId, response.code());
            }

            return formatPokemon(response.body());
        } catch (IOException e) {
            log.error("포켓몬 조회 실패", e);
            return String.format("포켓몬 정보를 가져올 수 없습니다: %s", e.getMessage());
        }
    }

    @McpTool(
            name = "get_pokemon_type",
            description = "PokéAPI에서 타입을 이름 또는 ID로 조회해, 상성(2배/0.5배/무효 등)을 요약해서 제공함. (예: 3, fire)"
    )
    public String getPokemonType(
            @McpToolParam(description = "타입 이름 또는 ID (예: fire, water, 3)", required = true) String nameOrId
    ) {
        try {
            var response = pokeAPIs.getType(PokeSlugMapper.type(nameOrId)).execute();
            if (!response.isSuccessful() || response.body() == null) {
                return String.format("타입 조회 실패: nameOrId=%s (HTTP %d)", nameOrId, response.code());
            }

            return formatType(response.body());
        } catch (IOException e) {
            log.error("타입 조회 실패", e);
            return String.format("타입 정보를 가져올 수 없습니다: %s", e.getMessage());
        }
    }

    @McpTool(
            name = "search_pokemon",
            description = "PokéAPI를 이용해 포켓몬을 복합 조건으로 검색. 조건(타입/특성/이름부분일치)을 조합해 교집합으로 결과를 반환함."
    )
    public String searchPokemon(
            @McpToolParam(description = "타입 필터(쉼표로 여러 개 가능). 예: fire,water", required = false) String types,
            @McpToolParam(description = "특성(ability) 필터(쉼표로 여러 개 가능). 예: levitate,static", required = false) String abilities,
            @McpToolParam(description = "이름 부분일치(소문자 권장). 예: pika", required = false) String nameContains,
            @McpToolParam(description = "반환할 최대 결과 수(기본 20, 최대 100)", required = false) String limit
    ) {
        int limitN = parseIntOrDefault(limit, 20);
        if (limitN > 100) limitN = 100;
        if (limitN < 1) limitN = 1;

        try {
            Set<String> result = null; // null이면 아직 필터 미적용

            // 1) 타입 교집합
            for (String type : splitCsvMapped(types, PokeSlugMapper::type)) {
                Set<String> byType = pokemonNamesFromType(type);
                result = intersect(result, byType);
            }

            // 2) 특성 교집합
            for (String ability : splitCsvMapped(abilities, PokeSlugMapper::ability)) {
                Set<String> byAbility = pokemonNamesFromAbility(ability);
                result = intersect(result, byAbility);
            }

            // 3) 이름 부분일치(필터가 전혀 없으면 전체 목록에서 스캔)
            String nameNeedle = normalize(nameContains);
            if (!nameNeedle.isEmpty()) {
                Set<String> byName = pokemonNamesByNameContains(nameNeedle, 2000);
                result = intersect(result, byName);
            }

            if (result == null) {
                return "검색 조건이 비어 있습니다. types/abilities/nameContains 중 하나 이상을 입력하세요.";
            }

            List<String> out = new ArrayList<>(result);
            if (out.isEmpty()) {
                return "조건에 맞는 포켓몬을 찾지 못했습니다.";
            }

            if (out.size() > limitN) {
                out = out.subList(0, limitN);
            }

            StringBuilder sb = new StringBuilder();
            sb.append("🔎 **포켓몬 복합 검색 결과**\n\n");
            sb.append(String.format("- 타입: %s\n", normalize(types).isEmpty() ? "없음" : types));
            sb.append(String.format("- 특성: %s\n", normalize(abilities).isEmpty() ? "없음" : abilities));
            sb.append(String.format("- 이름 부분일치: %s\n", nameNeedle.isEmpty() ? "없음" : nameNeedle));
            sb.append(String.format("- 결과(%d): %s\n", out.size(), String.join(", ", out)));
            sb.append("\n");
            sb.append("출처: PokéAPI");
            return sb.toString();
        } catch (IOException e) {
            log.error("복합 검색 실패", e);
            return String.format("검색에 실패했습니다: %s", e.getMessage());
        }
    }

    @McpTool(
            name = "recommend_pokemon_from_features",
            description = "여러 특징(타입/특성/이름/키/몸무게)을 기반으로 포켓몬 Top10을 추천. 일부 특징만 주어지면 결과가 부정확할 수 있음."
    )
    public String recommendPokemonFromFeatures(
            @McpToolParam(description = "타입 필터(쉼표로 여러 개 가능). 예: fire,water", required = false) String types,
            @McpToolParam(description = "특성(ability) 필터(쉼표로 여러 개 가능). 예: levitate,static", required = false) String abilities,
            @McpToolParam(description = "이름 부분일치(소문자 권장). 예: pika", required = false) String nameContains,
            @McpToolParam(description = "키(height) 최소값 (PokéAPI 단위 그대로, 예: 7)", required = false) String minHeight,
            @McpToolParam(description = "키(height) 최대값 (PokéAPI 단위 그대로, 예: 15)", required = false) String maxHeight,
            @McpToolParam(description = "몸무게(weight) 최소값 (PokéAPI 단위 그대로, 예: 50)", required = false) String minWeight,
            @McpToolParam(description = "몸무게(weight) 최대값 (PokéAPI 단위 그대로, 예: 300)", required = false) String maxWeight,

            @McpToolParam(description = "색상(color) 필터. 예: yellow, black", required = false) String color,
            @McpToolParam(description = "서식지(habitat) 필터. 예: forest, cave", required = false) String habitat,
            @McpToolParam(description = "세대(generation) 필터. 예: generation-i, generation-iii", required = false) String generation,
            @McpToolParam(description = "전설 포켓몬만(true/false)", required = false) String legendaryOnly,
            @McpToolParam(description = "환상 포켓몬만(true/false)", required = false) String mythicalOnly,
            @McpToolParam(description = "도감 설명(플레이버 텍스트) 키워드 포함", required = false) String flavorTextContains,
            @McpToolParam(description = "도감 설명 언어(기본 en). 예: en, ko", required = false) String flavorTextLang
    ) {
        int provided = countProvided(types, abilities, nameContains, minHeight, maxHeight, minWeight, maxWeight);
        provided += countProvided(color, habitat, generation, legendaryOnly, mythicalOnly, flavorTextContains);
        if (provided == 0) {
            return "적어도 하나의 특징은 필요합니다. types/abilities/nameContains/minHeight/maxHeight/minWeight/maxWeight 중 하나 이상을 입력하세요.";
        }

        Integer minH = parseNullableInt(minHeight);
        Integer maxH = parseNullableInt(maxHeight);
        Integer minW = parseNullableInt(minWeight);
        Integer maxW = parseNullableInt(maxWeight);

        String colorNeedle = normalize(color);
        String habitatNeedle = normalize(habitat);
        String generationNeedle = normalize(generation);
        Boolean legendary = parseNullableBoolean(legendaryOnly);
        Boolean mythical = parseNullableBoolean(mythicalOnly);
        String flavorNeedle = normalize(flavorTextContains);
        String lang = normalize(flavorTextLang);
        if (lang.isEmpty()) lang = "en";

        try {
            Set<String> candidates = buildCandidateSet(types, abilities, nameContains);
            if (candidates == null || candidates.isEmpty()) {
                return "조건에 맞는 후보를 찾지 못했습니다.";
            }

            // 후보가 너무 많으면 상위 일부만 상세 조회(캐시가 있어도 보호 장치 필요)
            int maxEvaluate = 200;
            List<String> candidateList = new ArrayList<>(candidates);
            if (candidateList.size() > maxEvaluate) {
                candidateList = candidateList.subList(0, maxEvaluate);
            }

            Map<String, Integer> scored = scoreCandidates(
                    candidateList,
                    splitCsvMapped(types, PokeSlugMapper::type),
                    splitCsvMapped(abilities, PokeSlugMapper::ability),
                    normalize(nameContains),
                    minH, maxH, minW, maxW
                    , colorNeedle, habitatNeedle, generationNeedle, legendary, mythical, flavorNeedle, lang
            );

            List<Map.Entry<String, Integer>> top = scored.entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())
                            .thenComparing(Map.Entry.comparingByKey()))
                    .limit(10)
                    .toList();

            if (top.isEmpty()) {
                return "조건에 맞는 후보를 찾지 못했습니다.";
            }

            boolean warnInaccurate = provided <= 2 && candidates.size() > 10;

            StringBuilder sb = new StringBuilder();
            sb.append("⭐ **특징 기반 포켓몬 추천 Top10**\n\n");
            sb.append(String.format("- 후보 수: %d (평가: %d)\n", candidates.size(), Math.min(candidates.size(), maxEvaluate)));
            sb.append(String.format("- 입력 특징 수: %d\n", provided));
            sb.append("\n");
            if (warnInaccurate) {
                sb.append("주의: 제공된 특징이 1~2개 수준이고 후보가 많아 결과가 정확하지 않을 수 있습니다. (특징을 더 추가하면 추천 품질이 올라갑니다.)\n\n");
            }

            int rank = 1;
            for (Map.Entry<String, Integer> e : top) {
                sb.append(String.format("%d) %s (score=%d)\n", rank++, e.getKey(), e.getValue()));
            }
            sb.append("\n");
            sb.append("출처: PokéAPI");
            return sb.toString();
        } catch (IOException e) {
            log.error("추천 실패", e);
            return String.format("추천에 실패했습니다: %s", e.getMessage());
        }
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase();
    }

    private int countProvided(String... values) {
        int c = 0;
        for (String v : values) {
            if (!normalize(v).isEmpty()) c++;
        }
        return c;
    }

    private Integer parseNullableInt(String value) {
        String v = normalize(value);
        if (v.isEmpty()) return null;
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Boolean parseNullableBoolean(String value) {
        String v = normalize(value);
        if (v.isEmpty()) return null;
        return switch (v) {
            case "true", "1", "yes", "y", "on", "예", "ㅇ", "네" -> true;
            case "false", "0", "no", "n", "off", "아니오", "ㄴ", "아니", "아냐" -> false;
            default -> null;
        };
    }

    private List<String> splitCsv(String csv) {
        String v = normalize(csv);
        if (v.isEmpty()) return Collections.emptyList();
        String[] parts = v.split(",");
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            String s = normalize(p);
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private interface Mapper {
        String map(String raw);
    }

    private List<String> splitCsvMapped(String csv, Mapper mapper) {
        List<String> raw = splitCsv(csv);
        if (raw.isEmpty()) return raw;
        List<String> out = new ArrayList<>();
        for (String r : raw) {
            String mapped = mapper.map(r);
            if (!mapped.isEmpty()) out.add(mapped);
        }
        return out;
    }

    private Set<String> buildCandidateSet(String types, String abilities, String nameContains) throws IOException {
        Set<String> result = null;

        for (String type : splitCsvMapped(types, PokeSlugMapper::type)) {
            Set<String> byType = pokemonNamesFromType(type);
            result = intersect(result, byType);
        }

        for (String ability : splitCsvMapped(abilities, PokeSlugMapper::ability)) {
            Set<String> byAbility = pokemonNamesFromAbility(ability);
            result = intersect(result, byAbility);
        }

        String nameNeedle = normalize(nameContains);
        if (!nameNeedle.isEmpty()) {
            Set<String> byName = pokemonNamesByNameContains(nameNeedle, 2000);
            result = intersect(result, byName);
        }

        return result;
    }

    private Map<String, Integer> scoreCandidates(
            List<String> candidates,
            List<String> types,
            List<String> abilities,
            String nameNeedle,
            Integer minH,
            Integer maxH,
            Integer minW,
            Integer maxW,
            String colorNeedle,
            String habitatNeedle,
            String generationNeedle,
            Boolean legendary,
            Boolean mythical,
            String flavorNeedle,
            String lang
    ) throws IOException {
        // stream 람다에서는 checked exception(IOEx) 전파가 곤란해서 단순 루프로 처리
        Map<String, Integer> out = new java.util.HashMap<>();
        for (String n : candidates) {
            int s = scoreOne(n, types, abilities, nameNeedle, minH, maxH, minW, maxW,
                    colorNeedle, habitatNeedle, generationNeedle, legendary, mythical, flavorNeedle, lang);
            if (s >= 0) {
                out.put(n, s);
            }
        }
        return out;
    }

    private int scoreOne(
            String name,
            List<String> requiredTypes,
            List<String> requiredAbilities,
            String nameNeedle,
            Integer minH,
            Integer maxH,
            Integer minW,
            Integer maxW,
            String colorNeedle,
            String habitatNeedle,
            String generationNeedle,
            Boolean legendary,
            Boolean mythical,
            String flavorNeedle,
            String lang
    ) throws IOException {
        int score = 0;

        JsonNode detail = getPokemonDetailCached(name);
        JsonNode species = null;
        boolean needsSpecies = !colorNeedle.isEmpty() || !habitatNeedle.isEmpty() || !generationNeedle.isEmpty()
                || legendary != null || mythical != null || !flavorNeedle.isEmpty();
        if (needsSpecies) {
            species = getPokemonSpeciesCached(name);
            if (!speciesMatches(species, colorNeedle, habitatNeedle, generationNeedle, legendary, mythical, flavorNeedle, lang)) {
                return -1; // hard filter
            }
            score += 2; // species 조건을 만족하면 소폭 가점
        }

        // 타입/특성/이름은 후보를 만드는 데 사용되지만, 점수에도 반영(추후 정렬 안정성)
        Set<String> hasTypes = extractNames(detail.path("types"), "type");
        Set<String> hasAbilities = extractNames(detail.path("abilities"), "ability");

        for (String t : requiredTypes) {
            if (hasTypes.contains(t)) score += 3;
        }
        for (String a : requiredAbilities) {
            if (hasAbilities.contains(a)) score += 3;
        }
        if (!nameNeedle.isEmpty() && normalize(name).contains(nameNeedle)) {
            score += 1;
        }

        Integer h = detail.path("height").isNumber() ? detail.path("height").asInt() : null;
        Integer w = detail.path("weight").isNumber() ? detail.path("weight").asInt() : null;

        if (inRange(h, minH, maxH)) score += 2;
        if (inRange(w, minW, maxW)) score += 2;

        return score;
    }

    private boolean inRange(Integer value, Integer min, Integer max) {
        if (value == null) return false;
        if (min != null && value < min) return false;
        if (max != null && value > max) return false;
        return (min != null || max != null);
    }

    private Set<String> extractNames(JsonNode array, String objKey) {
        Set<String> out = new HashSet<>();
        if (array != null && array.isArray()) {
            for (JsonNode n : array) {
                String name = n.path(objKey).path("name").asText(null);
                if (name != null) out.add(name);
            }
        }
        return out;
    }

    private JsonNode getPokemonDetailCached(String nameOrId) throws IOException {
        String key = normalize(nameOrId);
        var cached = POKEMON_DETAIL_CACHE.get(key);
        if (cached.isPresent()) return cached.get();

        var response = pokeAPIs.getPokemon(key).execute();
        if (!response.isSuccessful() || response.body() == null) {
            throw new IOException(String.format("포켓몬 상세 조회 실패: %s (HTTP %d)", nameOrId, response.code()));
        }
        POKEMON_DETAIL_CACHE.put(key, response.body());
        return response.body();
    }

    private JsonNode getPokemonSpeciesCached(String nameOrId) throws IOException {
        String key = normalize(nameOrId);
        var cached = POKEMON_SPECIES_CACHE.get(key);
        if (cached.isPresent()) return cached.get();

        var response = pokeAPIs.getPokemonSpecies(key).execute();
        if (!response.isSuccessful() || response.body() == null) {
            throw new IOException(String.format("포켓몬 species 조회 실패: %s (HTTP %d)", nameOrId, response.code()));
        }
        POKEMON_SPECIES_CACHE.put(key, response.body());
        return response.body();
    }

    private boolean speciesMatches(
            JsonNode species,
            String colorNeedle,
            String habitatNeedle,
            String generationNeedle,
            Boolean legendary,
            Boolean mythical,
            String flavorNeedle,
            String lang
    ) {
        if (species == null) return false;

        if (!colorNeedle.isEmpty()) {
            colorNeedle = PokeSlugMapper.color(colorNeedle);
            String c = species.path("color").path("name").asText("");
            if (!colorNeedle.equals(c)) return false;
        }
        if (!habitatNeedle.isEmpty()) {
            habitatNeedle = PokeSlugMapper.habitat(habitatNeedle);
            String h = species.path("habitat").path("name").asText("");
            if (!habitatNeedle.equals(h)) return false;
        }
        if (!generationNeedle.isEmpty()) {
            generationNeedle = PokeSlugMapper.generation(generationNeedle);
            String g = species.path("generation").path("name").asText("");
            if (!generationNeedle.equals(g)) return false;
        }
        if (legendary != null) {
            boolean v = species.path("is_legendary").asBoolean(false);
            if (legendary != v) return false;
        }
        if (mythical != null) {
            boolean v = species.path("is_mythical").asBoolean(false);
            if (mythical != v) return false;
        }
        if (!flavorNeedle.isEmpty()) {
            if (!flavorTextContains(species, flavorNeedle, lang)) return false;
        }
        return true;
    }

    private boolean flavorTextContains(JsonNode species, String needle, String lang) {
        JsonNode entries = species.path("flavor_text_entries");
        if (entries == null || !entries.isArray()) return false;
        for (JsonNode e : entries) {
            String l = e.path("language").path("name").asText("");
            if (!lang.equals(l)) continue;
            String text = e.path("flavor_text").asText("");
            String normalized = normalize(text).replace("\n", " ").replace("\f", " ");
            if (normalized.contains(needle)) return true;
        }
        return false;
    }
    private int parseIntOrDefault(String value, int defaultValue) {
        String v = normalize(value);
        if (v.isEmpty()) return defaultValue;
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private Set<String> intersect(Set<String> baseOrNull, Set<String> next) {
        if (baseOrNull == null) return next;
        baseOrNull.retainAll(next);
        return baseOrNull;
    }

    private Set<String> pokemonNamesFromType(String type) throws IOException {
        var response = pokeAPIs.getType(PokeSlugMapper.type(type)).execute();
        if (!response.isSuccessful() || response.body() == null) {
            throw new IOException(String.format("타입 조회 실패: %s (HTTP %d)", type, response.code()));
        }
        JsonNode pokemonArray = response.body().path("pokemon");
        Set<String> out = new LinkedHashSet<>();
        if (pokemonArray.isArray()) {
            for (JsonNode n : pokemonArray) {
                String name = n.path("pokemon").path("name").asText(null);
                if (name != null) out.add(name);
            }
        }
        return out;
    }

    private Set<String> pokemonNamesFromAbility(String ability) throws IOException {
        String mapped = PokeSlugMapper.ability(ability);
        var response = pokeAPIs.getAbility(mapped).execute();
        if (!response.isSuccessful() || response.body() == null) {
            throw new IOException(
                    String.format("특성 조회 실패: %s (매핑 후: %s, HTTP %d). 특성은 보통 영문 slug(static, levitate 등)로 입력해야 합니다.",
                            ability, mapped, response.code())
            );
        }
        JsonNode pokemonArray = response.body().path("pokemon");
        Set<String> out = new LinkedHashSet<>();
        if (pokemonArray.isArray()) {
            for (JsonNode n : pokemonArray) {
                String name = n.path("pokemon").path("name").asText(null);
                if (name != null) out.add(name);
            }
        }
        return out;
    }

    /**
     * 이름 부분일치를 위해 pokemon list를 페이지로 스캔.
     * maxScan은 네트워크/응답 비용을 제한하기 위한 안전장치.
     */
    private Set<String> pokemonNamesByNameContains(String needle, int maxScan) throws IOException {
        int offset = 0;
        int pageSize = 200;
        Set<String> out = new HashSet<>();

        while (offset < maxScan) {
            var response = pokeAPIs.listPokemon(pageSize, offset).execute();
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException(String.format("포켓몬 목록 조회 실패 (HTTP %d)", response.code()));
            }

            JsonNode results = response.body().path("results");
            if (!results.isArray() || results.isEmpty()) {
                break;
            }

            for (JsonNode r : results) {
                String name = r.path("name").asText(null);
                if (name != null && name.contains(needle)) out.add(name);
            }

            offset += pageSize;
        }

        return out;
    }

    private String formatPokemon(JsonNode root) {
        String name = text(root, "name");
        String id = text(root, "id");
        String height = text(root, "height");
        String weight = text(root, "weight");

        List<String> types = new ArrayList<>();
        JsonNode typesNode = root.path("types");
        if (typesNode.isArray()) {
            for (JsonNode t : typesNode) {
                String typeName = t.path("type").path("name").asText(null);
                if (typeName != null) types.add(typeName);
            }
        }

        List<String> abilities = new ArrayList<>();
        JsonNode abilitiesNode = root.path("abilities");
        if (abilitiesNode.isArray()) {
            for (JsonNode a : abilitiesNode) {
                String abilityName = a.path("ability").path("name").asText(null);
                if (abilityName != null) abilities.add(abilityName);
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("🎮 **포켓몬 정보**\n\n"));
        sb.append(String.format("- 이름: %s\n", name));
        sb.append(String.format("- ID: %s\n", id));
        sb.append(String.format("- 타입: %s\n", types.isEmpty() ? "정보없음" : String.join(", ", types)));
        sb.append(String.format("- 키(height): %s\n", height));
        sb.append(String.format("- 몸무게(weight): %s\n", weight));
        sb.append(String.format("- 특성: %s\n", abilities.isEmpty() ? "정보없음" : String.join(", ", abilities)));
        sb.append("\n");
        sb.append(String.format("출처: %s", "PokéAPI"));
        return sb.toString();
    }

    private String formatType(JsonNode root) {
        String name = text(root, "name");
        String id = text(root, "id");

        JsonNode damage = root.path("damage_relations");
        List<String> doubleFrom = names(damage.path("double_damage_from"));
        List<String> doubleTo = names(damage.path("double_damage_to"));
        List<String> halfFrom = names(damage.path("half_damage_from"));
        List<String> halfTo = names(damage.path("half_damage_to"));
        List<String> noFrom = names(damage.path("no_damage_from"));
        List<String> noTo = names(damage.path("no_damage_to"));

        StringBuilder sb = new StringBuilder();
        sb.append("🧩 **타입 정보**\n\n");
        sb.append(String.format("- 이름: %s\n", name));
        sb.append(String.format("- ID: %s\n", id));
        sb.append("\n");
        sb.append(String.format("받는 데미지\n- 2배: %s\n- 0.5배: %s\n- 무효: %s\n\n",
                joinOrNone(doubleFrom), joinOrNone(halfFrom), joinOrNone(noFrom)));
        sb.append(String.format("주는 데미지\n- 2배: %s\n- 0.5배: %s\n- 무효: %s\n",
                joinOrNone(doubleTo), joinOrNone(halfTo), joinOrNone(noTo)));
        sb.append("\n");
        sb.append(String.format("출처: %s", "PokéAPI"));
        return sb.toString();
    }

    private List<String> names(JsonNode array) {
        List<String> out = new ArrayList<>();
        if (array != null && array.isArray()) {
            for (JsonNode n : array) {
                String name = n.path("name").asText(null);
                if (name != null) out.add(name);
            }
        }
        return out;
    }

    private String joinOrNone(List<String> list) {
        return (list == null || list.isEmpty()) ? "없음" : String.join(", ", list);
    }

    private String text(JsonNode root, String field) {
        JsonNode n = root.get(field);
        if (n == null || n.isNull()) return "정보없음";
        if (n.isTextual()) return n.asText();
        if (n.isNumber()) return n.asText();
        return n.toString();
    }
}

