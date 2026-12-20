package com.technopartner.todo_app.service.otp;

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
        String html = service.render("Título", "Mensaje", "AB12CD34", "Nota");
        assertTrue(html.contains("AB12CD34"));
        assertTrue(html.contains("MiApp"));
        assertTrue(html.contains("Nota"));
    }

    @Test
    void sinCodigoNiNota_noDibujaEsasFilas() {
        String html = service.render("Aviso", "Mensaje", null, null);
        assertFalse(html.contains("letter-spacing"));
        assertFalse(html.contains("font-size:13px"));
    }

    @Test
    void escapaElTexto() {
        String html = service.render("<script>x</script>", "m", null, null);
        assertFalse(html.contains("<script>x"));
    }

    @Test
    void elNombreDelUsuarioSeEscapa() {
        String html = service.render("¡Bienvenido, <b>Ana</b>!", "m", null, null);
        assertFalse(html.contains("<b>Ana"));
    }
}
