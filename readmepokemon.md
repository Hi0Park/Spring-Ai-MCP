# 포켓몬 유추/추천 사용 예시

이 프로젝트는 `spring-ai-app`(LLM) ↔ `mcp-server`(MCP Tools, PokéAPI 연동) 구조로,
사용자가 준 힌트(특징)를 바탕으로 AI가 MCP Tool을 사용해 **후보를 좁히고 Top10을 추천/유추**합니다.

## 실행 전제
- `mcp-server`가 실행 중이어야 합니다. (기본: `http://localhost:8081`)
- `spring-ai-app`이 `mcp-server`에 연결되어 Tool을 인식해야 합니다. (현재 설정은 `spring-ai-app`의 `application.yaml`에 포함)

## 1) AI 유추 엔드포인트 호출 (spring-ai-app)

- **POST** `/api/ollama/pokemon/guess`
- Body는 아래 형태입니다.

```json
{
  "hints": "여기에 힌트를 자연어로 적어주세요"
}
```

### 힌트 예시(권장)

> 참고: 힌트는 한국어로 적어도 됩니다. 다만 PokéAPI의 타입/특성/세대/색/서식지 같은 필터 값은 내부적으로 영문 slug로 변환되어 사용됩니다.

#### 타입 + 특성(ability)
```json
{
  "hints": "타입은 electric이고 ability는 static이야. 이름에 pika가 들어가."
}
```

#### 타입 2개(복합 타입)
```json
{
  "hints": "불/비행 타입이고, 세대는 generation-i 쪽이었으면 좋겠어."
}
```

#### 키/몸무게 범위 + 타입
```json
{
  "hints": "물 타입이고 키(height)는 5~15, 몸무게(weight)는 50~300 사이였으면 좋겠어."
}
```

#### 종(species) 기반(색/서식지/세대/전설·환상/도감설명 키워드)
```json
{
  "hints": "색상은 yellow이고 세대는 generation-i, 전설은 아니었으면 해. 도감 설명에 mouse 같은 단어가 들어갔던 것 같아(영문 기준)."
}
```

### 정확도 주의
- 힌트가 **1~2개뿐**이면 후보가 많아질 수 있어 **정확하지 않을 수 있습니다.**
- 이 경우 AI는 경고를 표시하고, 추가로 물어볼 힌트(타입/특성/세대/색/서식지/키·몸무게/설명 키워드)를 제안하도록 설계되어 있습니다.

## 2) MCP Tool(참고)
AI는 내부적으로 아래 MCP Tool을 활용해 후보를 좁힙니다(직접 호출은 보통 AI가 수행).

- `search_pokemon`: 타입/특성/이름부분일치로 후보 교집합 검색
- `recommend_pokemon_from_features`: 특징 기반 Top10 추천(타입/특성/이름/키·몸무게 + species 기반 특징)
- `get_pokemon`: 단일 포켓몬 상세 검증
- `get_pokemon_type`: 타입 상성 요약

## 3) ability(특성) 입력 예시
ability는 PokéAPI의 **영문 소문자 이름**을 씁니다.

- 예: `static`, `levitate`, `intimidate`, `overgrow`, `blaze`, `torrent`, `swift-swim`, `chlorophyll`

가장 안전한 방법은:
1) `get_pokemon`으로 아무 포켓몬을 조회해 “특성”에 표시되는 문자열을 확인하고
2) 그 값을 그대로 힌트에 사용하는 것입니다.

