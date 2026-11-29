package com.sajith.quotaguard.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sajith.quotaguard.limiter.RateLimiter;
import com.sajith.quotaguard.service.TenantService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class TenantControllerTest {

    private final TenantService tenants = mock(TenantService.class);
    private final MockMvc mvc = MockMvcBuilders
        .standaloneSetup(new TenantController(tenants, mock(RateLimiter.class)))
        .build();

    @Test
    void create_withZeroRefill_isRejectedWith400() throws Exception {
        mvc.perform(post("/api/tenants")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"acme\",\"capacity\":10,\"refillPerSec\":0}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail", containsString("refillPerSec must be > 0")));

        verify(tenants, never()).create(anyString(), anyInt(), anyDouble());
    }
}
