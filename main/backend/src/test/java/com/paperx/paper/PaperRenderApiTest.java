package com.paperx.paper;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperRenderApiTest {

    @Autowired MockMvc mockMvc;
    @MockBean PaperPageRenderer renderer;
    @MockBean UserAccountRepository userAccountRepository;

    private static final UserAccount DEMO_USER = new UserAccount(
            1001L, "demo", "hash", "ENABLED", true, true, List.of("USER"));

    @Test
    @WithMockUser(username = "demo")
    void returnsPngForOwnedPaper() throws Exception {
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A};
        when(userAccountRepository.findByUsername("demo")).thenReturn(Optional.of(DEMO_USER));
        when(renderer.render(anyLong(), anyLong(), anyInt(), anyInt())).thenReturn(png);

        mockMvc.perform(get("/api/v1/papers/{paperId}/pages/{pageNo}/render", 4001L, 1)
                        .param("width", "1200"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(png));
    }

    @Test
    @WithMockUser(username = "demo")
    void returnsBadRequestForInvalidWidth() throws Exception {
        when(userAccountRepository.findByUsername("demo")).thenReturn(Optional.of(DEMO_USER));
        when(renderer.render(anyLong(), anyLong(), anyInt(), eq(10)))
                .thenThrow(new PaperPageRenderer.PaperRenderInvalidWidthException(10));

        mockMvc.perform(get("/api/v1/papers/{paperId}/pages/{pageNo}/render", 4001L, 1)
                        .param("width", "10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAPER_RENDER_INVALID_WIDTH"));
    }
}