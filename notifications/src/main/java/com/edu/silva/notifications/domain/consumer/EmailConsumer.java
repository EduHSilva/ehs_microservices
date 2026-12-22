package com.edu.silva.notifications.domain.consumer;

import com.edu.silva.common.dtos.EmailDTO;
import com.edu.silva.notifications.domain.entities.Email;
import com.edu.silva.notifications.services.impl.EmailServiceImpl;
import com.edu.silva.notifications.services.impl.I18nServiceImpl;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class EmailConsumer {

    private static final Logger log = LoggerFactory.getLogger(EmailConsumer.class);

    private final EmailServiceImpl emailService;
    private final I18nServiceImpl i18n;

    @RabbitListener(queues = "${broker.queue.email.name}")
    public void listenEmailQueue(@Payload EmailDTO dto) {
        if (dto == null) {
            log.warn("Ignoring null e-mail payload");
            return;
        }
        Email email = new Email();
        email.setUserID(dto.getUserID());
        email.setEmailTo(dto.getEmailTo());

        if (!setSubjectAndContent(email, dto)) {
            return;
        }

        emailService.sendEmail(email);
    }

    private boolean setSubjectAndContent(Email email, EmailDTO dto) {
        if (dto.getEmailType() == null) {
            log.warn("Ignoring e-mail without type for user {}", dto.getUserID());
            return false;
        }
        String tag = dto.getLocaleTag();
        Locale locale = tag == null || tag.isBlank()
                ? Locale.forLanguageTag("pt-BR")
                : Locale.forLanguageTag(tag);
        String username = dto.getUsername() == null ? "" : dto.getUsername();

        String subject;
        String body;
        String btnLabel;

        {
            switch (dto.getEmailType()) {
                case NEW_USER:
                    subject = i18n.getMessage("welcome.subject", locale, username);
                    body = i18n.getMessage("welcome.body", locale, username);
                    btnLabel = i18n.getMessage("welcome.button", locale, username);
                    break;

                case APP_ACCESS:
                    String app = dto.getVariables() == null
                            ? ""
                            : String.valueOf(dto.getVariables().getOrDefault("app", ""));
                    subject = i18n.getMessage("appAccess.subject", locale);
                    body = i18n.getMessage("appAccess.body", locale, username, app);
                    btnLabel = i18n.getMessage("appAccess.button", locale);
                    break;

                case PASSWORD_RESET:
                    subject = i18n.getMessage("passwordReset.subject", locale);
                    body = i18n.getMessage("passwordReset.body", locale, username);
                    btnLabel = i18n.getMessage("passwordReset.button", locale);
                    break;

                case FITNESS_INVITE:
                    String professional = dto.getVariables() == null
                            ? ""
                            : String.valueOf(dto.getVariables().getOrDefault("professional", ""));
                    subject = i18n.getMessage("fitnessInvite.subject", locale);
                    body = i18n.getMessage("fitnessInvite.body", locale, username, professional);
                    btnLabel = i18n.getMessage("fitnessInvite.button", locale);
                    break;

                case FINANCES_ACCOUNT_INVITE:
                    String owner = dto.getVariables() == null
                            ? ""
                            : String.valueOf(dto.getVariables().getOrDefault("owner", ""));
                    String account = dto.getVariables() == null
                            ? ""
                            : String.valueOf(dto.getVariables().getOrDefault("account", ""));
                    subject = i18n.getMessage("financesInvite.subject", locale);
                    body = i18n.getMessage("financesInvite.body", locale, username, owner, account);
                    btnLabel = i18n.getMessage("financesInvite.button", locale);
                    break;

                case FINANCES_ACCOUNT_REMOVED:
                    String removedBy = dto.getVariables() == null
                            ? ""
                            : String.valueOf(dto.getVariables().getOrDefault("owner", ""));
                    String removedAccount = dto.getVariables() == null
                            ? ""
                            : String.valueOf(dto.getVariables().getOrDefault("account", ""));
                    subject = i18n.getMessage("financesRemoved.subject", locale);
                    body = i18n.getMessage("financesRemoved.body", locale, username, removedAccount, removedBy);
                    btnLabel = "";
                    break;

                default:
                    log.warn("Ignoring unsupported e-mail type: {}", dto.getEmailType());
                    return false;
            }

            Map<String, Object> variables = new HashMap<>();
            variables.put("body", body == null ? "" : body);
            variables.put("title", subject == null ? "" : subject);
            variables.put("username", username);
            variables.put("buttonUrl", dto.getBtnURL() == null ? "" : dto.getBtnURL());
            variables.put("buttonLabel", btnLabel == null ? "" : btnLabel);

            String html = emailService.render("email", locale, variables);

            email.setSubject(subject);
            email.setContent(html);
            return true;
        }
    }
}

