package com.example.sprain.ai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
//import org.springframework.ai.chat.client.advisor.QuestionAnswerAdvisor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RagService {

    private final ChatClient.Builder chatClientBuilder;
    private final VectorStore vectorStore;

    public String ask(String question) {
        log.info("RAG 질문: {}", question);

        List<Document> relevantDocs = vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(question)
                        .topK(5)
                        .build()
        );

        if (relevantDocs == null || relevantDocs.isEmpty()) {
            log.warn("관련 문서를 찾을 수 없음");
            return "관련 정보를 찾을 수 없습니다. 다른 질문을 해주세요.";
        }

        log.info("검색된 문서: {} 개", relevantDocs.size());

        String context = relevantDocs.stream()
                .map(doc -> doc.getFormattedContent())
                .collect(Collectors.joining("\n\n---\n\n"));

        String prompt = String.format("""
                다음 문서들을 참고하여 질문에 답변해주세요.
                문서에 없는 내용은 답변하지 마세요.
                
                [참고 문서]
                %s
                
                [질문]
                %s
                
                [답변]
                """, context, question);

        ChatClient chatClient = chatClientBuilder.build();
        String answer = chatClient.prompt()
                .user(prompt)
                .call()
                .content();

        log.info("RAG 답변 생성 완료");
        return answer;
    }

//    public String askWithAdvisor(String question) {
//        log.info("RAG (Advisor) 질문: {}", question);
//
//        ChatClient chatClient = chatClientBuilder
//                .defaultAdvisors(new QuestionAnswerAdvisor(vectorStore))
//                .build();
//
//        return chatClient.prompt()
//                .user(question)
//                .call()
//                .content();
//    }

    public List<Document> searchDocuments(String query, int topK) {
        return vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(query)
                        .topK(topK)
                        .build()
        );
    }

    public List<Document> searchWithScore(String query, int topK, double threshold) {
        return vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(query)
                        .topK(topK)
                        .similarityThreshold(threshold)
                        .build()
        );
    }
}