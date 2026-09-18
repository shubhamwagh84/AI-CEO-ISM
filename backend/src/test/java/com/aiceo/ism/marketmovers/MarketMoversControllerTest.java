package com.aiceo.ism.marketmovers;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MarketMoversControllerTest {
    private final MarketMoversService service = mock(MarketMoversService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new MarketMoversController(service))
            .build();

    @Test
    void persistentPathCannotBeCapturedAsCategory() throws Exception {
        mockMvc.perform(get("/api/market-movers/persistent").param("windowMinutes", "5"))
                .andExpect(status().isOk());

        verify(service).persistentMovers(5);
    }

    @Test
    void unknownCategoryDoesNotReachCategoryHandler() throws Exception {
        mockMvc.perform(get("/api/market-movers/persistent-unknown"))
                .andExpect(status().isNotFound());
    }
}
