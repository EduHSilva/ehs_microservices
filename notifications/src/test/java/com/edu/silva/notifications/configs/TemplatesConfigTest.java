package com.edu.silva.notifications.configs;

import com.github.jknack.handlebars.Handlebars;
import com.github.jknack.handlebars.Template;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TemplatesConfigTest {

    @Test
    void shouldRenderEmailTemplateFromClasspath() throws IOException {
        Handlebars handlebars = new TemplatesConfig().handlebars();
        Template template = handlebars.compile("email");

        String html = template.apply(Map.of(
                "locale", "pt-BR",
                "title", "Assunto",
                "body", "<p>Corpo</p>",
                "footer", "rodapé",
                "buttonUrl", "https://example.com/btn",
                "buttonLabel", "Confirmar"
        ));

        assertThat(html)
                .contains("<html lang=\"pt-BR\">")
                .contains("<title>Assunto</title>")
                .contains("<h2>Assunto</h2>")
                .contains("<p>Corpo</p>")
                .contains("href=\"https://example.com/btn\"")
                .contains("Confirmar")
                .contains("rodapé");
    }

    @Test
    void shouldHideButtonWhenUrlIsMissing() throws IOException {
        Handlebars handlebars = new TemplatesConfig().handlebars();
        Template template = handlebars.compile("email");

        String html = template.apply(Map.of(
                "locale", "en",
                "title", "Subject",
                "body", "Body",
                "footer", "Footer"
        ));

        assertThat(html).doesNotContain("class=\"btn\"");
    }
}
