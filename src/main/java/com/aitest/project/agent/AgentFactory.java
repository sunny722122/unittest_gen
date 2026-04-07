package com.aitest.project.agent;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import org.springframework.stereotype.Component;

@Component
public class AgentFactory {

    private final ChatModel chatLanguageModel;

    public AgentFactory(ChatModel chatLanguageModel) {
        this.chatLanguageModel = chatLanguageModel;
    }

    public TestGeneratorAgent createTestGeneratorAgent() {
        return AiServices.builder(TestGeneratorAgent.class)
                .chatModel(chatLanguageModel)
                .build();
    }
}
