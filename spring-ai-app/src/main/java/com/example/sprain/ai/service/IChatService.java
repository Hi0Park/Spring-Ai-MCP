package com.example.sprain.ai.service;

public interface IChatService {
    String chat(String message);
    String chatWithRole(String message, String systemPrompt);
    String chatWithOptions(String message, double temperature);
    String translateText(String text, String targetLanguage);
    String generateCode(String description, String language);
}
