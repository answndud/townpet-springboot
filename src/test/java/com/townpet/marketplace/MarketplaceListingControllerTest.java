package com.townpet.marketplace;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresTestContainer;
import jakarta.servlet.http.Cookie;
import java.util.Objects;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Tag("integration")
class MarketplaceListingControllerTest {
  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    PostgresTestContainer.register(registry);
  }

  @Autowired MockMvc mockMvc;

  @Test
  void groupBuyCompatibilityUsesMarketplaceLifecycle() throws Exception {
    Cookie member = login("demo-member-1@townpet.local");
    MvcResult result =
        mockMvc
            .perform(
                post("/api/lounges/breeds/golden/groupbuys")
                    .cookie(member)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"title\":\"Golden food group buy\",\"description\":\"Shared order\",\"priceKrw\":32000}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.kind").value("GROUP_BUY"))
            .andExpect(jsonPath("$.status").value("AVAILABLE"))
            .andReturn();
    String id =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(result.getResponse().getContentAsString())
            .path("id")
            .asText();
    mockMvc
        .perform(get("/api/lounges/breeds/golden/groupbuys"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(id));
  }

  @Test
  void memberCreatesSellListingAndSharePricePolicyIsRejected() throws Exception {
    Cookie member = login("demo-member-1@townpet.local");
    MvcResult result =
        mockMvc
            .perform(
                post("/api/v1/marketplace/listings")
                    .cookie(member)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"kind\":\"SELL\",\"title\":\"Dog carrier\","
                            + "\"description\":\"Clean and lightly used\",\"priceKrw\":15000}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.kind").value("SELL"))
            .andExpect(jsonPath("$.status").value("AVAILABLE"))
            .andExpect(jsonPath("$.priceKrw").value(15000))
            .andReturn();
    com.fasterxml.jackson.databind.JsonNode created =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(result.getResponse().getContentAsString());
    String id = created.path("id").asText();
    long version = created.path("version").asLong();

    mockMvc
        .perform(get("/api/v1/marketplace/listings/{id}", id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("Dog carrier"));
    mockMvc
        .perform(get("/api/v1/marketplace/listings").param("kind", "SELL").param("limit", "10"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(id));

    mockMvc.perform(get("/api/v1/marketplace/listings").param("q", "Dog").param("searchField", "TITLE"))
        .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(id));
    mockMvc.perform(get("/api/v1/marketplace/listings").param("q", "Dog").param("searchField", "BODY"))
        .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    mockMvc.perform(get("/api/v1/marketplace/listings").param("q", "%"))
        .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    mockMvc.perform(get("/api/v1/marketplace/listings").param("searchField", "INVALID"))
        .andExpect(status().isBadRequest());

    mockMvc
        .perform(
            patch("/api/v1/marketplace/listings/{id}", id)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"title\":\"Large dog carrier\",\"description\":\"Updated\","
                        + "\"priceKrw\":18000,\"version\":"
                        + version
                        + "}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("Large dog carrier"))
        .andExpect(jsonPath("$.version").value(1));
    version = 1;

    mockMvc
        .perform(
            patch("/api/v1/marketplace/listings/{id}/status", id)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"RESERVED\",\"version\":" + version + "}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("RESERVED"));
    mockMvc
        .perform(
            patch("/api/v1/marketplace/listings/{id}", id)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"title\":\"Too late\",\"description\":\"Locked\","
                        + "\"priceKrw\":20000,\"version\":2}"))
        .andExpect(status().isConflict());
    mockMvc
        .perform(
            patch("/api/v1/marketplace/listings/{id}/status", id)
                .cookie(login("demo-member-2@townpet.local"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CANCELLED\",\"version\":2}"))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            patch("/api/v1/marketplace/listings/{id}/status", id)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"COMPLETED\",\"version\":2}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("COMPLETED"));
    mockMvc.perform(get("/api/v1/marketplace/listings/{id}", id)).andExpect(status().isNotFound());

    mockMvc
        .perform(
            post("/api/v1/marketplace/listings")
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"kind\":\"SHARE\",\"title\":\"Free toys\","
                        + "\"description\":\"Pick up\",\"priceKrw\":1}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void reservedListingStaysReadableAndFinishedListingIsOwnerOnly() throws Exception {
    Cookie owner = login("demo-member-1@townpet.local");
    Cookie other = login("demo-member-2@townpet.local");
    String id =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(
                mockMvc
                    .perform(
                        post("/api/v1/marketplace/listings")
                            .cookie(owner)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(
                                "{\"kind\":\"SELL\",\"title\":\"Cat tower\","
                                    + "\"description\":\"Sturdy\",\"priceKrw\":9000}"))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse()
                    .getContentAsString())
            .path("id")
            .asText();

    changeStatus(owner, id, "RESERVED", 0);
    expectReadable(id, "RESERVED", owner);
    expectReadable(id, "RESERVED", other);
    mockMvc.perform(get("/api/v1/marketplace/listings/{id}", id)).andExpect(status().isOk());
    mockMvc.perform(get("/marketplace/{id}", id)).andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/marketplace/listings").param("q", "Cat tower"))
        .andExpect(jsonPath("$").isEmpty());

    changeStatus(owner, id, "AVAILABLE", 1);
    expectReadable(id, "AVAILABLE", owner);

    changeStatus(owner, id, "COMPLETED", 2);
    expectReadable(id, "COMPLETED", owner);
    mockMvc
        .perform(get("/api/v1/marketplace/listings/{id}", id).cookie(other))
        .andExpect(status().isNotFound());
    mockMvc.perform(get("/api/v1/marketplace/listings/{id}", id)).andExpect(status().isNotFound());
    mockMvc.perform(get("/marketplace/{id}", id)).andExpect(status().isNotFound());
  }

  private void changeStatus(Cookie owner, String id, String nextStatus, long version)
      throws Exception {
    mockMvc
        .perform(
            patch("/api/v1/marketplace/listings/{id}/status", id)
                .cookie(owner)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + nextStatus + "\",\"version\":" + version + "}"))
        .andExpect(status().isOk());
  }

  private void expectReadable(String id, String expectedStatus, Cookie viewer) throws Exception {
    mockMvc
        .perform(get("/api/v1/marketplace/listings/{id}", id).cookie(viewer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(expectedStatus));
  }

  private Cookie login(String email) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\",\"password\":\"townpet-demo-123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    return Objects.requireNonNull(result.getResponse().getCookie("SESSION"));
  }
}
