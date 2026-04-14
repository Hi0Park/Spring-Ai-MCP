package com.example.sprain.ai.dto;

import java.util.List;

public record SearchDocumentResponse(
        String query,
        int resultCount,
        List<DocumentInfo> documents
) { }
