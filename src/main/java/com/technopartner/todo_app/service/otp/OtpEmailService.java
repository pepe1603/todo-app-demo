package com.technopartner.todo_app.service.otp;

import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

@Slf4j
@Service
@RequiredArgsConstructor
public class OtpEmailService {

    private final JavaMailSender mailSender;
    private final TemplateEngine templateEngine;

    private static final DateTimeFormatter NOTICE_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z");

    @Value("${spring.mail.from:onboarding@resend.dev}")
    private String fromEmail;

    @Value("${app.name:TechnoPartner}")
    private String appName;

    @Async
    public void sendOtpEmail(String email, String otp) {
        send(email, "Código de verificación - " + appName, "Código de verificación",
                "Usa este código para verificar tu cuenta. Expira en 5 minutos.", otp,
                "Si no solicitaste este código, ignora este mensaje.");
    }

    @Async
    public void sendPasswordResetEmail(String email, String resetToken) {
        send(email, "Recuperación de contraseña - " + appName, "Recuperación de contraseña",
                "Usa este código para recuperar tu contraseña. Expira en 15 minutos.", resetToken,
                "Si no solicitaste este código, ignora este mensaje.");
    }

    /** Aviso de seguridad (login, logout, cuenta creada) con fecha y hora; sin código. */
    @Async
    public void sendNotice(String email, String titulo, String mensaje) {
        String cuando = ZonedDateTime.now().format(NOTICE_DATE);
        send(email, titulo + " - " + appName, titulo, mensaje + " (" + cuando + ")", null,
                "Si no fuiste tú, cambia tu contraseña.");
    }

    /** Bienvenida tras verificar la cuenta: saluda por el nombre, sin la nota de seguridad. */
    @Async
    public void sendWelcome(String email, String fullName) {
        send(email, "Bienvenido a " + appName, "¡Bienvenido, " + fullName + "!",
                "Tu cuenta fue verificada y ya puedes empezar a usar " + appName + ".", null, null);
    }

    /** Un solo HTML neutro (templates/email/mensaje.html); codigo y nota son opcionales. */
    String render(String titulo, String mensaje, String codigo, String nota) {
        Context ctx = new Context();
        ctx.setVariable("app", appName);
        ctx.setVariable("titulo", titulo);
        ctx.setVariable("mensaje", mensaje);
        ctx.setVariable("codigo", codigo);
        ctx.setVariable("nota", nota);
        return templateEngine.process("email/mensaje", ctx);
    }

    private void send(String to, String subject, String titulo, String mensaje, String codigo, String nota) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setFrom(fromEmail);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(render(titulo, mensaje, codigo, nota), true);
            mailSender.send(message);
            log.info("Email '{}' enviado a {}", titulo, to);
        } catch (Exception e) {
            log.error("Error al enviar email '{}' a {}: {}", titulo, to, e.getMessage());
        }
    }
}
