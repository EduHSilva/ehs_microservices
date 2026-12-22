package com.edu.silva.assistant.web;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ChatRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private void assertViolationOn(Set<ConstraintViolation<ChatRequest>> violations, String path) {
        assertThat(violations)
                .anySatisfy(violation -> assertThat(violation.getPropertyPath().toString()).isEqualTo(path));
    }

    @Test
    void shouldAcceptValidRequest() {
        ChatRequest request = new ChatRequest(
                List.of(new ChatMessage("user", "oi")), "acc-1", "2026-12", "pt-BR");

        assertThat(validator.validate(request)).isEmpty();
    }

    @Test
    void shouldAcceptBoundaryMessageCountAndLength() {
        List<ChatMessage> messages = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            messages.add(new ChatMessage(i % 2 == 0 ? "user" : "assistant", "x".repeat(4000)));
        }
        ChatRequest request = new ChatRequest(messages, "acc-1", null, null);

        assertThat(validator.validate(request)).isEmpty();
    }

    @Test
    void shouldRejectNullEmptyOrTooManyMessages() {
        ChatRequest nullMessages = new ChatRequest(null, "acc-1", null, null);
        ChatRequest emptyMessages = new ChatRequest(List.of(), "acc-1", null, null);
        List<ChatMessage> tooMany = new ArrayList<>();
        for (int i = 0; i < 21; i++) {
            tooMany.add(new ChatMessage("user", "oi"));
        }
        ChatRequest excessMessages = new ChatRequest(tooMany, "acc-1", null, null);

        assertViolationOn(validator.validate(nullMessages), "messages");
        assertViolationOn(validator.validate(emptyMessages), "messages");
        assertViolationOn(validator.validate(excessMessages), "messages");
    }

    @Test
    void shouldRejectNullBlankOrMissingAccountId() {
        ChatRequest nullAccount = new ChatRequest(List.of(new ChatMessage("user", "oi")), null, null, null);
        ChatRequest blankAccount = new ChatRequest(List.of(new ChatMessage("user", "oi")), "   ", null, null);

        assertViolationOn(validator.validate(nullAccount), "accountId");
        assertViolationOn(validator.validate(blankAccount), "accountId");
    }

    @Test
    void shouldValidateNestedMessages() {
        ChatRequest invalidRole = new ChatRequest(
                List.of(new ChatMessage("system", "oi")), "acc-1", null, null);
        ChatRequest blankContent = new ChatRequest(
                List.of(new ChatMessage("user", "   ")), "acc-1", null, null);
        ChatRequest tooLongContent = new ChatRequest(
                List.of(new ChatMessage("user", "x".repeat(4001))), "acc-1", null, null);
        ChatRequest nullContent = new ChatRequest(
                List.of(new ChatMessage("user", null)), "acc-1", null, null);

        Set<ConstraintViolation<ChatRequest>> roleViolations = validator.validate(invalidRole);
        assertViolationOn(roleViolations, "messages[0].role");
        assertThat(roleViolations)
                .anySatisfy(violation -> assertThat(violation.getMessage())
                        .isEqualTo("role must be user or assistant"));
        assertViolationOn(validator.validate(blankContent), "messages[0].content");
        assertViolationOn(validator.validate(tooLongContent), "messages[0].content");
        assertViolationOn(validator.validate(nullContent), "messages[0].content");
    }

    @Test
    void shouldAcceptAssistantMessageWhenItIsNotTheLastOne() {
        ChatRequest request = new ChatRequest(
                List.of(new ChatMessage("user", "oi"), new ChatMessage("assistant", "resposta"),
                        new ChatMessage("user", "mais")),
                "acc-1", null, null);

        assertThat(validator.validate(request)).isEmpty();
    }
}
