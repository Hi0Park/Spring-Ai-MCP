package com.example.sprain.ai.service;

import com.example.sprain.ai.entity.DocumentEntity;
import com.example.sprain.ai.repository.DocumentRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.TextReader;
import org.springframework.ai.transformer.splitter.TextSplitter;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentService {
    private final VectorStore vectorStore;
    private final DocumentRepository documentRepository;

    @Transactional
    public DocumentEntity uploadDocument(MultipartFile file) throws IOException {
        log.info("문서 업로드 시작: {}", file.getOriginalFilename());

        String content = new String(file.getBytes(), StandardCharsets.UTF_8);

        DocumentEntity documentEntity = DocumentEntity.builder()
                .id(UUID.randomUUID().toString())
                .filename(file.getOriginalFilename())
                .content(content)
                .contentType(file.getContentType())
                .build();

        List<Document> chunks = splitDocument(content, documentEntity.getId(),
                file.getOriginalFilename());
        documentEntity.setChunkCount(chunks.size());
        documentRepository.save(documentEntity);

        vectorStore.add(chunks);

        log.info("문서 업로드 완료: {} ({} chunks)", file.getOriginalFilename(), chunks.size());

        return documentEntity;
    }

    private List<Document> splitDocument(String content, String documentId, String filename) {
        TextSplitter splitter = new TokenTextSplitter(
                500,    // 기본 청크 크기
                100,    // 최소 청크 크기
                5,      // 임베딩할 최소 청크 크기
                1,      // 최대 청크 수
                true    // 구분자 유지 여부
        );

        Map<String, Object> metadata = new HashMap<>();
        metadata.put("document_id", documentId);
        metadata.put("filename", filename);
        metadata.put("source", "user_upload");

        Document document = new Document(content, metadata);

        return splitter.split(document);
    }

    private List<Document> splitDocumentWithReader(MultipartFile file, String documentId) throws IOException {
        Resource resource = new ByteArrayResource(file.getBytes()) {
            @Override
            public String getFilename() {
                return file.getOriginalFilename();
            }
        };

        TextReader textReader = new TextReader(resource);
        textReader.getCustomMetadata().put("document_id", documentId);
        textReader.getCustomMetadata().put("filename", file.getOriginalFilename());
        textReader.getCustomMetadata().put("source", "user_upload");

        List<Document> documents = textReader.get();

        TextSplitter splitter = new TokenTextSplitter();
        return splitter.split(documents);
    }

    @Transactional
    public DocumentEntity addTextDocument(String filename, String content) {
        log.info("텍스트 문서 추가: {}", filename);

        // 1. 먼저 엔티티를 빌드합니다. (ID는 아직 없습니다)
        DocumentEntity documentEntity = DocumentEntity.builder()
                .filename(filename)
                .content(content)
                .contentType("text/plain")
                .chunkCount(0) // 일단 0으로 세팅
                .build();

        // 2. ⭐ 중요: 먼저 DB에 저장해서 ID를 발급받습니다!
        // saveAndFlush를 쓰면 즉시 DB에 INSERT를 날리고 생성된 ID를 객체에 채워줍니다.
        documentEntity = documentRepository.saveAndFlush(documentEntity);

        // 3. 이제 발급받은 진짜 ID(documentEntity.getId())를 사용합니다.
        // 이 시점에는 ID가 절대 null이 아니므로 Spring AI가 좋아합니다.
        List<Document> chunks = splitDocument(content, documentEntity.getId(), filename);

        // 4. 청크 개수 업데이트 및 벡터 스토어 저장
        documentEntity.setChunkCount(chunks.size());
        vectorStore.add(chunks);

        return documentEntity;
    }

    public List<DocumentEntity> getAllDocument() {
        return documentRepository.findAll();
    }

    @Transactional
    public void deleteDocument(String documentId) {
        log.info("문서 삭제: {}", documentId);

        DocumentEntity document = documentRepository.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("문서를 찾을 수 없습니다: " + documentId));

        documentRepository.deleteById(documentId);

        try {
            // 1. FilterExpressionBuilder를 사용해 타입 세이프하게 필터 생성
            // "document_id == 'ID'" 형태를 빌더로 안전하게 만듭니다.

            // ✅ M6에서는 이 방식이 가장 정확합니다.
            SearchRequest searchRequest = SearchRequest.builder()
                    .query("")               // 검색어 (필터링이 목적이므로 빈 문자열)
                    .filterExpression("document_id == '" + documentId + "'") // 필터 조건
                    .topK(1000)              // 가져올 최대 개수
                    .build();                // 최종 객체 생성

            // 3. 필터링된 문서 조각들의 ID 추출
            List<String> chunkIds = vectorStore.similaritySearch(searchRequest)
                    .stream()
                    .map(doc -> doc.getId()) // Vector DB 내부의 고유 ID (UUID 등)
                    .toList();

            // 4. 삭제 실행
            if (!chunkIds.isEmpty()) {
                vectorStore.delete(chunkIds);
                log.info("문서 [ID: {}] 관련 벡터 데이터 {}건 삭제 완료", documentId, chunkIds.size());
            } else {
                log.warn("삭제할 벡터 데이터를 찾지 못했습니다. (ID: {})", documentId);
            }

        } catch (Exception e) {
            log.error("Vector Store 삭제 작업 중 오류 발생: {}", e.getMessage(), e);
        }
    }

    @Transactional
    public void deleteAll() {
        log.info("데이터 일괄 삭제 중...");

        documentRepository.deleteAllInBatch();

        log.info("데이터 일괄 삭제 완료.");
    }

    public List<Document> searchInDocument(String documentId, String query, int topK) {
        return vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(query)
                        .filterExpression("document_id == '" + documentId + "'")
                        .topK(topK)
                        .build()
        );
    }
}
