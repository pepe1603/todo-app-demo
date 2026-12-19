package com.technopartner.todo_app.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

import io.jsonwebtoken.Claims;

class JwtUtilsTest {

    private final JwtUtils jwt = new JwtUtils("test-secret-test-secret-test-secret-0123456789", 900_000L);

    @Test
    void authTimeSurvivesRenewalAndEachTokenGetsItsOwnId() {
        long loginAt = 1_700_000_000L;

        Claims first = jwt.parse(jwt.generateToken("ana@test.dev", loginAt));
        Claims renewed = jwt.parse(jwt.generateToken("ana@test.dev", jwt.getAuthTime(first)));

        assertEquals(loginAt, jwt.getAuthTime(renewed));
        assertNotEquals(first.getId(), renewed.getId());
    }

    @Test
    void refreshCountTravelsInTheTokenAndStartsAtZero() {
        assertEquals(0, jwt.getRefreshCount(jwt.parse(jwt.generateToken("ana@test.dev"))));
        assertEquals(2, jwt.getRefreshCount(jwt.parse(jwt.generateToken("ana@test.dev", 1_700_000_000L, 2))));
    }

    @Test
    void defaultsAuthTimeToNowOnLogin() {
        Claims claims = jwt.parse(jwt.generateToken("ana@test.dev"));
        assertEquals(claims.getIssuedAt().toInstant().getEpochSecond(), jwt.getAuthTime(claims), 2);
    }
}
