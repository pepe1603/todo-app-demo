package com.pepe1603dev.todoapp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.pepe1603dev.todoapp.dto.EmailRequest;
import com.pepe1603dev.todoapp.dto.ForgotPasswordRequest;
import com.pepe1603dev.todoapp.dto.LoginRequest;
import com.pepe1603dev.todoapp.dto.RegisterRequest;
import com.pepe1603dev.todoapp.dto.VerifyOtpRequest;
import com.pepe1603dev.todoapp.entity.User;
import com.pepe1603dev.todoapp.repository.UserRepository;
import com.pepe1603dev.todoapp.security.JwtUtils;
import com.pepe1603dev.todoapp.security.TokenRevocationService;
import com.pepe1603dev.todoapp.service.otp.OtpEmailService;
import com.pepe1603dev.todoapp.service.otp.OtpService;

/** Un email identifica a una sola cuenta: sin importar mayúsculas y reservado mientras el registro está pendiente. */
class AuthServiceEmailTest {

    @Test
    void todosLosDtoNormalizanElEmail() {
        RegisterRequest r = new RegisterRequest();
        r.setEmail("  Ana@Test.DEV ");
        LoginRequest l = new LoginRequest();
        l.setEmail("ANA@test.dev");
        VerifyOtpRequest v = new VerifyOtpRequest();
        v.setEmail("Ana@test.dev ");
        EmailRequest e = new EmailRequest();
        e.setEmail(" ana@TEST.dev");
        ForgotPasswordRequest f = new ForgotPasswordRequest();
        f.setEmail("ana@test.DEV");

        for (String email : new String[] { r.getEmail(), l.getEmail(), v.getEmail(), e.getEmail(), f.getEmail() }) {
            assertEquals("ana@test.dev", email);
        }
    }

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final OtpService otp = mock(OtpService.class);
    private final OtpEmailService mail = mock(OtpEmailService.class);

    @SuppressWarnings("unchecked")
    private AuthService service() {
        when(encoder.encode(anyString())).thenReturn("HASH-NUEVO");
        return new AuthService(users, encoder, mock(JwtUtils.class), otp, mail,
                mock(RedisTemplate.class), mock(TokenRevocationService.class));
    }

    private RegisterRequest registro(String nombre, String email, String pw) {
        RegisterRequest r = new RegisterRequest();
        r.setFullName(nombre);
        r.setEmail(email);
        r.setPassword(pw);
        return r;
    }

    private User cuenta(boolean verificada) {
        User u = new User();
        u.setEmail("ana@test.dev");
        u.setFullName("Intruso");
        u.setPassword("HASH-DEL-INTRUSO");
        u.setVerified(verificada);
        when(users.findByEmail("ana@test.dev")).thenReturn(Optional.of(u));
        return u;
    }

    @Test
    void registroPendiente_elUltimoRegistroSustituyeLaContrasenaYElCodigoAnteriorDejaDeValer() {
        User pendiente = cuenta(false);
        when(otp.generateOtp("ana@test.dev")).thenReturn("654321");

        service().register(registro("Ana", "ANA@test.dev", "MiClave123"));

        assertEquals("Ana", pendiente.getFullName());
        assertEquals("HASH-NUEVO", pendiente.getPassword());
        verify(users).save(pendiente);                       // la misma cuenta: no se crea otra
        verify(otp).generateOtp("ana@test.dev");             // código nuevo: sustituye al anterior
        verify(mail).sendOtpEmail("ana@test.dev", "654321");
    }

    @Test
    void cuentaVerificada_noSeTocaYLaRespuestaEsLaMisma() {
        User verificada = cuenta(true);

        service().register(registro("Otro", "ana@test.dev", "OtraClave123"));

        assertEquals("Intruso", verificada.getFullName());
        assertEquals("HASH-DEL-INTRUSO", verificada.getPassword());
        verify(users, never()).save(any());
        verify(mail, never()).sendOtpEmail(anyString(), anyString());
    }

    @Test
    void laContrasenaDemasiadoLargaFallaIgualExistaONoLaCuenta() {
        cuenta(true);
        AuthService s = service();
        String larga = "x".repeat(73);

        org.junit.jupiter.api.Assertions.assertThrows(com.pepe1603dev.todoapp.exception.ApiException.class,
                () -> s.register(registro("A", "ana@test.dev", larga)));
        org.junit.jupiter.api.Assertions.assertThrows(com.pepe1603dev.todoapp.exception.ApiException.class,
                () -> s.register(registro("A", "nadie@test.dev", larga)));
    }

    @Test
    void dosRegistrosSimultaneos_elPerdedorRecibeLaMismaRespuestaYNoUnError500() {
        when(users.findByEmail("ana@test.dev")).thenReturn(Optional.empty());
        when(users.save(any())).thenThrow(new org.springframework.dao.DataIntegrityViolationException("uk_users_email"));

        var respuesta = service().register(registro("Ana", "ana@test.dev", "MiClave123"));

        assertEquals("ana@test.dev", respuesta.getEmail());
        verify(mail, never()).sendOtpEmail(anyString(), anyString()); // el ganador ya envió su código
    }
}
