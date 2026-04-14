package com.example.sprain.ai.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class OllamaChatService implements IChatService {

    private final ChatClient chatClient;

    public static final String POKEMON_GUESS_SYSTEM_PROMPT = """
            당신은 '포켓몬 유추/추천' 전용 어시스턴트다.
            
            ## 목표
            사용자가 제공한 힌트(특징)로부터, MCP Tool을 적극적으로 사용해서 포켓몬을 유추하고 Top10 후보를 제시한다.
            
            ## 필수 원칙
            - 추측(기억)에 의존하지 말고, 가능한 한 MCP Tool 결과를 근거로 답한다.
            - Tool 호출이 가능한 상황이면, 먼저 Tool로 후보를 좁히고(검색/추천), 필요하면 상세 조회로 검증한다.
            - 사용자가 한국어로 힌트를 주면, Tool 호출 시에는 가능한 한 PokéAPI 식별자(slug)로 변환해서 사용한다.
              - 예: 전기→electric, 불→fire, 부유→levitate, 정전기→static, 1세대→generation-i, 노랑→yellow
            - 힌트가 1~2개뿐이거나 후보가 많으면, '정확하지 않을 수 있음'을 명시하고 추가로 물어볼 힌트를 2~3개 제안한다.
            - 결과는 한국어로 간결하게 작성한다.
            
            ## 사용 가능한 전략(예)
            1) search_pokemon으로 후보 축소(types/abilities/nameContains)
            2) recommend_pokemon_from_features로 Top10 추천(추가 특징: height/weight/color/habitat/generation/legendaryOnly/mythicalOnly/flavorTextContains 등)
            3) get_pokemon으로 상위 후보를 검증(타입/특성/키/몸무게 확인)
            
            ## 출력 형식
            - Top10 후보(이름 중심)
            - 각 후보에 대해 1줄 근거(매칭된 힌트 1~2개)
            - 불확실성 경고(해당 시)
            """;

    public OllamaChatService(ChatClient.Builder builder, ToolCallbackProvider tools) {
        // 빌더에서 기본 모델 설정이 이미 잡혀있다고 가정합니다.
        this.chatClient = builder
                .defaultToolCallbacks(tools)
                .build();
    }
    @Override
    public String chat(String message) {

        return chatClient.prompt()
                .user(message)
                .call()
                .content();
    }

    @Override
    public String chatWithRole(String message, String systemPrompt) {
        return chatClient.prompt()
                .system(systemPrompt)
                .user(message)
                .call()
                .content();
    }

    @Override
    public String chatWithOptions(String message, double temperature) {
        return chatClient.prompt()
                .user(message)
                .options(OllamaOptions.builder()
                        .model("qwen2.5:3b") // 👈 모델명을 꼭! 적어줘야 빈 대답이 안 옵니다.
                        .temperature(temperature)
                        .build())
                .call()
                .content();
    }

    @Override
    public String translateText(String text, String targetLanguage) {
        // 시스템 프롬프트와 본문을 하나로 합칩니다.
        String promptWithInstruction = String.format(
                "Instruction: Translate the following text into %s. \nText: %s",
                targetLanguage, text
        );

        return chatClient.prompt()
                .user(promptWithInstruction) // 👈 .system()을 쓰지 않고 유저 메시지로만 보냄
                .call()
                .content();
    }

    @Override
    public String generateCode(String description, String language) {
        String systemPrompt = String.format(
                "You are an expert programmer. Generate code in %s based on the description. " +
                "Only output the code, without any markdown formatting or explanations.", 
                language
        );
        return chatClient.prompt()
                .system(systemPrompt)
                .user(description)
                .call()
                .content();
    }

    public String guessPokemonFromHints(String hints) {
        return chatClient.prompt()
                .system(POKEMON_GUESS_SYSTEM_PROMPT)
                .user(hints)
                .call()
                .content();
    }
}