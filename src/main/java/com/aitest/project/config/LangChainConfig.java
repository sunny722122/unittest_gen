package com.aitest.project.config;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Slf4j
@Configuration
public class LangChainConfig {

    @Bean
    public ChatModel chatLanguageModel() {
        ChatModel chatModel = OllamaChatModel.builder()
                .baseUrl("http://localhost:11434")
                .modelName("codegemma:7b")
                .temperature(0.1)
                .timeout(Duration.ofMinutes(8))
                .logRequests(true)
                .logResponses(true)
                .build();
        String testResult=chatModel.chat("What is langchain?");
        log.info("Model test result : {}", testResult);
        return chatModel;
    }
}
