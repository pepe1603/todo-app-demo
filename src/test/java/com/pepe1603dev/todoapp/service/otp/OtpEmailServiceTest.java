package com.pepe1603dev.todoapp.service.otp;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/** La plantilla HTML muestra el código, omite lo opcional y escapa el texto. */
class OtpEmailServiceTest {

    private OtpEmailService service;

    @BeforeEach
    void setUp() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        service = new OtpEmailService(mock(JavaMailSender.class), engine);
        ReflectionTestUtils.setField(service, "appName", "MiApp");
    }

    @Test
    void conCodigo_loMuestraEnElHtml() {
        String html = service.render("Notificación", "Título", "Mensaje", "AB12CD34", "Nota", null, null);
        assertTrue(html.contains("AB12CD34"));
        assertTrue(html.contains("MiApp"));
        assertTrue(html.contains("Nota"));
    }

    @Test
    void sinCodigoNiNota_noDibujaEsasFilas() {
        String html = service.render("Alerta", "Aviso", "Mensaje", null, null, null, null);
        assertFalse(html.contains("letter-spacing"));
        assertFalse(html.contains("font-size:13px"));
        assertFalse(html.contains("Hola,"));
    }

    @Test
    void escapaElTexto() {
        String html = service.render("Alerta", "<script>x</script>", "m", null, null, null, null);
        assertFalse(html.contains("<script>x"));
    }

    @Test
    void elNombreDelUsuarioSeEscapa() {
        String html = service.render("Notificación", "¡Bienvenido, <b>Ana</b>!", "m", null, null, null, null);
        assertFalse(html.contains("<b>Ana"));
    }

    @Test
    void elTipoAparecePorNombreYAlertaTieneOtroColor() {
        String alerta = service.render("Alerta", "t", "m", null, null, null, null);
        String aviso = service.render("Notificación", "t", "m", null, null, null, null);
        assertTrue(alerta.contains("Alerta") && alerta.contains("#b91c1c"));
        assertTrue(aviso.contains("Notificación") && !aviso.contains("#b91c1c"));
    }

    @Test
    void conNombreYFraseSaludaYLaMuestra() {
        String html = service.render("Alerta", "Inicio de sesión", "m", null, null, "Ana", "Pequeños avances, grandes resultados.");
        assertTrue(html.contains("Hola, Ana"));
        assertTrue(html.contains("Pequeños avances, grandes resultados."));
    }

    @Test
    void laPlantillaNoLlevaImagenesYLaTarjetaEsRedondeadaYCentrada() {
        String html = service.render("Alerta", "t", "m", null, null, null, null);
        assertFalse(html.contains("<img"));
        assertTrue(html.contains("border-radius:16px") && html.contains("align=\"center\""));
    }

    @Test
    void hayFrasesMotivadoras() {
        assertTrue(OtpEmailService.FRASES.size() >= 3);
    }
}
