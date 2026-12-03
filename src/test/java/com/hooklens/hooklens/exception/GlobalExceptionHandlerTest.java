
package com.hooklens.hooklens.exception;

import com.hooklens.hooklens.dto.response.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GlobalExceptionHandlerTest {

    @Test
    void shouldReturnInternalServerErrorWithSafeMessage() {

        GlobalExceptionHandler handler =
                new GlobalExceptionHandler();

        HttpServletRequest request =
                mock(HttpServletRequest.class);

        when(request.getRequestURI())
                .thenReturn("/api/v1/developer/events");

        Exception exception =
                new RuntimeException("Database password leaked");

        ResponseEntity<ApiErrorResponse> response =
                handler.handleUnexpectedException(exception, request);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR,
                response.getStatusCode());

        assertNotNull(response.getBody());

        assertEquals(500, response.getBody().status());

        assertEquals(
                "An unexpected error occurred",
                response.getBody().message()
        );

        assertEquals(
                "/api/v1/developer/events",
                response.getBody().path()
        );

        assertFalse(
                response.getBody().toString()
                        .contains("Database password leaked")
        );
    }

    @Test
    void shouldRedactWebhookTokenFromErrorPath() {

        GlobalExceptionHandler handler =
                new GlobalExceptionHandler();

        HttpServletRequest request =
                mock(HttpServletRequest.class);

        when(request.getRequestURI())
                .thenReturn("/e/abc123secret");

        Exception exception =
                new RuntimeException("Unexpected error");

        ResponseEntity<ApiErrorResponse> response =
                handler.handleUnexpectedException(exception, request);

        assertNotNull(response.getBody());

        assertEquals(
                "/e/[REDACTED]",
                response.getBody().path()
        );

        assertFalse(
                response.getBody().path().contains("abc123secret")
        );
    }
}
