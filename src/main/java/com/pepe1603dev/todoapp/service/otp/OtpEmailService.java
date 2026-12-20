package com.pepe1603dev.todoapp.service.otp;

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
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.time.format.DateTimeFormatter;

@Slf4j
@Service
@RequiredArgsConstructor
public class OtpEmailService {

    private final JavaMailSender mailSender;
    private final TemplateEngine templateEngine;

    static final String ALERTA = "Alerta";
    static final String NOTIFICACION = "Notificación";
    static final List<String> FRASES = List.of(
            "Hoy es un buen día para avanzar un paso más.",
            "Lo que haces hoy construye lo que logras mañana.",
            "Pequeños avances, grandes resultados.",
            "Organiza tu día y cumple tus metas.",
            "Una tarea a la vez: así se llega lejos.");

    private static final DateTimeFormatter NOTICE_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z");

    @Value("${spring.mail.from:onboarding@resend.dev}")
    private String fromEmail;

    @Value("${app.name:Todo App}")
    private String appName;

    @Async
    public void sendOtpEmail(String email, String otp) {
        send(email, "Código de verificación - " + appName, NOTIFICACION, "Código de verificación",
                "Usa este código para verificar tu cuenta. Expira en 5 minutos.", otp,
                "Si no solicitaste este código, ignora este mensaje.", null, null);
    }

    @Async
    public void sendPasswordResetEmail(String email, String resetToken) {
        send(email, "Recuperación de contraseña - " + appName, NOTIFICACION, "Recuperación de contraseña",
                "Usa este código para recuperar tu contraseña. Expira en 15 minutos.", resetToken,
                "Si no solicitaste este código, ignora este mensaje.", null, null);
    }

    /** Aviso de seguridad (login, logout, cuenta creada) con fecha y hora; sin código. */
    @Async
    public void sendNotice(String email, String titulo, String mensaje) {
        String cuando = ZonedDateTime.now().format(NOTICE_DATE);
        send(email, titulo + " - " + appName, ALERTA, titulo, mensaje + " (" + cuando + ")", null,
                "Si no fuiste tú, cambia tu contraseña.", null, null);
    }

    /** Aviso de inicio de sesión: saluda por el nombre y añade una frase motivadora. */
    @Async
    public void sendLoginNotice(String email, String fullName) {
        String cuando = ZonedDateTime.now().format(NOTICE_DATE);
        send(email, "Inicio de sesión - " + appName, ALERTA, "Inicio de sesión",
                "Se inició sesión en tu cuenta (" + cuando + ")", null,
                "Si no fuiste tú, cambia tu contraseña.", fullName, FRASES.get(ThreadLocalRandom.current().nextInt(FRASES.size())));
    }

    /** Bienvenida tras verificar la cuenta: saluda por el nombre, sin la nota de seguridad. */
    @Async
    public void sendWelcome(String email, String fullName) {
        send(email, "Bienvenido a " + appName, NOTIFICACION, "¡Bienvenido, " + fullName + "!",
                "Tu cuenta fue verificada y ya puedes empezar a usar " + appName + ".", null, null, null, null);
    }

    /** Un solo HTML neutro (templates/email/mensaje.html); codigo y nota son opcionales. */
    String render(String tipo, String titulo, String mensaje, String codigo, String nota, String nombre, String frase) {
        Context ctx = new Context();
        ctx.setVariable("app", appName);
        ctx.setVariable("tipo", tipo);
        ctx.setVariable("alerta", ALERTA.equals(tipo));
        ctx.setVariable("nombre", nombre);
        ctx.setVariable("frase", frase);
        ctx.setVariable("titulo", titulo);
        ctx.setVariable("mensaje", mensaje);
        ctx.setVariable("codigo", codigo);
        ctx.setVariable("nota", nota);
        return templateEngine.process("email/mensaje", ctx);
    }

    private void send(String to, String subject, String tipo, String titulo, String mensaje, String codigo, String nota,
                      String nombre, String frase) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setFrom(fromEmail);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(render(tipo, titulo, mensaje, codigo, nota, nombre, frase), true);
            mailSender.send(message);
            log.info("Email '{}' enviado a {}", titulo, to);
        } catch (Exception e) {
            log.error("Error al enviar email '{}' a {}: {}", titulo, to, e.getMessage());
        }
    }
}
