package dev.ippre.api;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import dev.ippre.authorization.Payments;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.DelegatingServletInputStream;

class BoundaryTest {
    @Test
    void ambiguousKeysNeverReachTheService() throws Exception {
        var service = mock(Payments.class);
        var api = new PaymentApi(service, null, null);
        var request = mock(HttpServletRequest.class);
        when(request.getInputStream()).thenReturn(new DelegatingServletInputStream(java.io.InputStream.nullInputStream()));
        when(request.getHeaders("Idempotency-Key"))
                .thenReturn(Collections.enumeration(List.of("req_left", "req_right")));
        assertThrows(IllegalArgumentException.class, () -> api.transition(UUID.randomUUID(), "settle", request));
        verifyNoInteractions(service);
    }
}
