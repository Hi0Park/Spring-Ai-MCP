package com.example.sprian.poke;

import java.util.HashMap;
import java.util.Map;

public final class PokeSlugMapper {
    private static final Map<String, String> TYPE = new HashMap<>();
    private static final Map<String, String> COLOR = new HashMap<>();
    private static final Map<String, String> HABITAT = new HashMap<>();
    private static final Map<String, String> GENERATION = new HashMap<>();
    private static final Map<String, String> ABILITY = new HashMap<>();

    static {
        // Types (18)
        putAll(TYPE,
                "노말", "normal",
                "불", "fire",
                "불꽃", "fire",
                "물", "water",
                "전기", "electric",
                "풀", "grass",
                "얼음", "ice",
                "격투", "fighting",
                "독", "poison",
                "땅", "ground",
                "비행", "flying",
                "에스퍼", "psychic",
                "벌레", "bug",
                "바위", "rock",
                "고스트", "ghost",
                "드래곤", "dragon",
                "악", "dark",
                "강철", "steel",
                "페어리", "fairy"
        );

        // Colors (PokéAPI species.color)
        putAll(COLOR,
                "검정", "black",
                "검은색", "black",
                "파랑", "blue",
                "파란색", "blue",
                "갈색", "brown",
                "회색", "gray",
                "초록", "green",
                "녹색", "green",
                "분홍", "pink",
                "핑크", "pink",
                "보라", "purple",
                "빨강", "red",
                "빨간색", "red",
                "하양", "white",
                "흰색", "white",
                "노랑", "yellow",
                "노란색", "yellow"
        );

        // Habitats (PokéAPI species.habitat)
        putAll(HABITAT,
                "초원", "grassland",
                "풀밭", "grassland",
                "숲", "forest",
                "바다", "sea",
                "도시", "urban",
                "동굴", "cave",
                "산", "mountain",
                "황무지", "rough-terrain",
                "희귀", "rare",
                "물가", "waters-edge"
        );

        // Generations
        putAll(GENERATION,
                "1세대", "generation-i",
                "2세대", "generation-ii",
                "3세대", "generation-iii",
                "4세대", "generation-iv",
                "5세대", "generation-v",
                "6세대", "generation-vi",
                "7세대", "generation-vii",
                "8세대", "generation-viii",
                "9세대", "generation-ix",
                "세대1", "generation-i",
                "세대2", "generation-ii",
                "세대3", "generation-iii",
                "세대4", "generation-iv",
                "세대5", "generation-v",
                "세대6", "generation-vi",
                "세대7", "generation-vii",
                "세대8", "generation-viii",
                "세대9", "generation-ix"
        );

        // Abilities (일부만: 자주 쓰는 것 위주)
        putAll(ABILITY,
                "정전기", "static",
                "부유", "levitate",
                "위협", "intimidate",
                "심록", "overgrow",
                "맹화", "blaze",
                "급류", "torrent",
                "엽록소", "chlorophyll",
                "쓱쓱", "swift-swim",
                "탈피", "shed-skin",
                "프레셔", "pressure"
        );
    }

    private PokeSlugMapper() {}

    public static String type(String raw) {
        return mapOrKeep(TYPE, raw);
    }

    public static String color(String raw) {
        return mapOrKeep(COLOR, raw);
    }

    public static String habitat(String raw) {
        return mapOrKeep(HABITAT, raw);
    }

    public static String generation(String raw) {
        return mapOrKeep(GENERATION, raw);
    }

    public static String ability(String raw) {
        return mapOrKeep(ABILITY, raw);
    }

    private static String mapOrKeep(Map<String, String> dict, String raw) {
        if (raw == null) return "";
        String v = raw.trim().toLowerCase();
        if (v.isEmpty()) return "";
        // 이미 영문 slug로 보이면 그대로
        if (v.matches("[a-z0-9\\-]+")) return v;
        String mapped = dict.get(v);
        return mapped != null ? mapped : v;
    }

    private static void putAll(Map<String, String> m, String... pairs) {
        for (int i = 0; i < pairs.length; i += 2) {
            m.put(pairs[i].trim().toLowerCase(), pairs[i + 1]);
        }
    }
}

