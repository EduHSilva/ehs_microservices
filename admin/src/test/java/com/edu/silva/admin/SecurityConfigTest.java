package com.edu.silva.admin;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "admin.monitor.username=monitor",
        "admin.monitor.password=monitor-secret"
})
@AutoConfigureMockMvc
class SecurityConfigTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void healthIsPublicForDockerHealthcheck() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    @Test
    void panelAndApiRequireLogin() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        mockMvc.perform(get("/instances"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void loginPageIsPublic() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk());
    }

    @Test
    void configuredUserCanLogInAndAccessApi() throws Exception {
        MvcResult loginPage = mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andReturn();
        Cookie csrf = loginPage.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(csrf);

        MvcResult login = mockMvc.perform(post("/login")
                        .cookie(csrf)
                        .param("_csrf", csrf.getValue())
                        .param("username", "monitor")
                        .param("password", "monitor-secret"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andReturn();

        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        mockMvc.perform(get("/instances").session(session))
                .andExpect(status().isOk());
    }

    @Test
    void authenticatedSessionCanAccessProtectedEndpoints() throws Exception {
        mockMvc.perform(get("/instances").with(user("monitor").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void logoutEndsSessionUsingXsrfCookie() throws Exception {
        MvcResult loginPage = mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andReturn();
        Cookie loginCsrf = loginPage.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(loginCsrf);

        MvcResult login = mockMvc.perform(post("/login")
                        .cookie(loginCsrf)
                        .param("_csrf", loginCsrf.getValue())
                        .param("username", "monitor")
                        .param("password", "monitor-secret"))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        MvcResult page = mockMvc.perform(get("/instances")
                        .session(session)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn();
        Cookie csrfAfterLogin = page.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(csrfAfterLogin);

        mockMvc.perform(post("/logout")
                        .session(session)
                        .cookie(csrfAfterLogin)
                        .param("_csrf", csrfAfterLogin.getValue()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));

        mockMvc.perform(get("/instances").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }
}
