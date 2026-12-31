package com.zjgsu.jby.notification.controller;

import com.zjgsu.jby.notification.config.GatewayGuardFilter;
import com.zjgsu.jby.notification.store.NotificationStore;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationControllerTest {
    private final NotificationStore store = mock(NotificationStore.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new NotificationController(store)).addFilters(new GatewayGuardFilter("test-only")).build();
    private static final String BASE = "/api/notifications";

    @Test void ownerCanRead() throws Exception {
        mvc.perform(get(BASE + "/7").header("X-Gateway-Secret", "test-only")
                .header("X-User-Id", "7")).andExpect(status().isOk());
        verify(store).forUser(7L);
    }

    @Test void otherUserCannotRead() throws Exception {
        mvc.perform(get(BASE + "/7").header("X-Gateway-Secret", "test-only")
                .header("X-User-Id", "8")).andExpect(status().isForbidden());
        verifyNoInteractions(store);
    }

    @Test void requiresGateway() throws Exception {
        mvc.perform(get(BASE + "/7")).andExpect(status().isForbidden());
        verifyNoInteractions(store);
    }

    @Test void protectsNewRoutesByDefault() throws Exception {
        mvc.perform(get("/api/future")).andExpect(status().isForbidden());
        mvc.perform(get(BASE).header("X-Gateway-Secret", "incorrect")).andExpect(status().isForbidden());
        verifyNoInteractions(store);
    }

    @Test void administrativeViewsRequireAdmin() throws Exception {
        for (String path : new String[]{BASE, BASE + "/summary"}) {
            mvc.perform(get(path).header("X-Gateway-Secret", "test-only")
                    .header("X-User-Role", "STUDENT")).andExpect(status().isForbidden());
            mvc.perform(get(path).header("X-Gateway-Secret", "test-only")
                    .header("X-User-Role", "ADMIN")).andExpect(status().isOk());
        }
        verify(store, times(2)).all();
    }
}
