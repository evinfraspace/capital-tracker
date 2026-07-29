package com.evinfraspace.CapitalTracker.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.evinfraspace.CapitalTracker.account.dto.OpeningSnapshotResponse;
import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;
import com.evinfraspace.CapitalTracker.web.dto.OpeningSnapshotForm;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
class OpeningSnapshotPageIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private ObjectMapper objectMapper;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
	}

	@Test
	void newSnapshotPage_containsDynamicRowControls() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("UI dyn page " + suffix, "OTHER", "RUB");

		MvcResult page = mockMvc.perform(get("/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isOk())
				.andExpect(view().name("opening-snapshot"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Добавить позицию")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Добавить денежный остаток")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("cash-row-template")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("position-row-template")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("opening-snapshot.js")))
				.andReturn();

		OpeningSnapshotForm form = (OpeningSnapshotForm) page.getModelAndView().getModel().get("form");
		assertThat(form.getPositions()).hasSize(1);
		assertThat(form.getCashBalances()).hasSize(1);
		assertThat(page.getResponse().getContentAsString()).doesNotContain("positionSlotCount");
	}

	@Test
	void ninePositions_savedAndDisplayed() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("UI nine pos " + suffix, "OTHER", "RUB");
		List<UUID> instruments = new ArrayList<>();
		for (int i = 0; i < 9; i++) {
			instruments.add(createInstrument("N" + i + suffix, "Nine " + i, "STOCK", "RUB"));
		}

		MockHttpServletRequestBuilder request = post("/accounts/{id}/opening-snapshot", accountId)
				.param("effectiveAtLocal", "2026-01-01T00:00:00")
				.param("note", "nine")
				.param("cashBalances[0].currency", "RUB")
				.param("cashBalances[0].amount", "1000");
		for (int i = 0; i < 9; i++) {
			request = request
					.param("positions[" + i + "].instrumentId", instruments.get(i).toString())
					.param("positions[" + i + "].quantity", String.valueOf(i + 1))
					.param("positions[" + i + "].valuationUnitPrice", String.valueOf(100 + i));
		}

		mockMvc.perform(request)
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/accounts/" + accountId + "/opening-snapshot"));

		MvcResult page = mockMvc.perform(get("/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isOk())
				.andReturn();

		OpeningSnapshotResponse snapshot =
				(OpeningSnapshotResponse) page.getModelAndView().getModel().get("snapshot");
		OpeningSnapshotForm form = (OpeningSnapshotForm) page.getModelAndView().getModel().get("form");
		assertThat(snapshot.positions()).hasSize(9);
		assertThat(form.getPositions()).hasSize(9);
	}

	@Test
	void multipleCashCurrencies_saved() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("UI multi cash " + suffix, "OTHER", "RUB");

		mockMvc.perform(post("/accounts/{id}/opening-snapshot", accountId)
						.param("effectiveAtLocal", "2026-01-01T00:00:00")
						.param("cashBalances[0].currency", "RUB")
						.param("cashBalances[0].amount", "1000")
						.param("cashBalances[1].currency", "CNY")
						.param("cashBalances[1].amount", "200")
						.param("cashBalances[2].currency", "")
						.param("cashBalances[2].amount", "")
						.param("positions[0].instrumentId", "")
						.param("positions[0].quantity", "")
						.param("positions[0].valuationUnitPrice", ""))
				.andExpect(status().is3xxRedirection());

		MvcResult api = mockMvc.perform(get("/api/accounts/{id}/opening-snapshot", accountId))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode body = objectMapper.readTree(api.getResponse().getContentAsString());
		assertThat(body.get("cashBalances")).hasSize(2);
	}

	@Test
	void partiallyFilledCashRow_validationError_preservesRows() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("UI partial cash " + suffix, "OTHER", "RUB");

		putSnapshot(accountId, """
				{
				  "effectiveAt": "2026-01-01T00:00:00Z",
				  "source": "MANUAL",
				  "note": "keep-ui",
				  "cashBalances": [{"currency":"RUB","amount":5000}],
				  "positions": []
				}
				""");

		MvcResult page = mockMvc.perform(post("/accounts/{id}/opening-snapshot", accountId)
						.param("effectiveAtLocal", "2026-01-01T00:00:00")
						.param("note", "bad")
						.param("cashBalances[0].currency", "RUB")
						.param("cashBalances[0].amount", "1000")
						.param("cashBalances[1].currency", "CNY")
						.param("cashBalances[1].amount", "")
						.param("positions[0].instrumentId", "")
						.param("positions[0].quantity", "")
						.param("positions[0].valuationUnitPrice", ""))
				.andExpect(status().isOk())
				.andExpect(view().name("opening-snapshot"))
				.andExpect(model().attribute("errorCode", "OPENING_SNAPSHOT_CASH_INVALID"))
				.andReturn();

		OpeningSnapshotForm form = (OpeningSnapshotForm) page.getModelAndView().getModel().get("form");
		assertThat(form.getCashBalances()).hasSize(2);
		assertThat(form.getCashBalances().get(1).getCurrency()).isEqualTo("CNY");

		OpeningSnapshotResponse snapshot =
				(OpeningSnapshotResponse) page.getModelAndView().getModel().get("snapshot");
		assertThat(snapshot.note()).isEqualTo("keep-ui");
		assertThat(snapshot.cashBalances().getFirst().amount()).isEqualByComparingTo("5000");
	}

	@Test
	void partiallyFilledPositionRow_validationError() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("UI partial pos " + suffix, "OTHER", "RUB");
		UUID instrumentId = createInstrument("UIP" + suffix, "UI Partial", "STOCK", "RUB");

		mockMvc.perform(post("/accounts/{id}/opening-snapshot", accountId)
						.param("effectiveAtLocal", "2026-01-01T00:00:00")
						.param("cashBalances[0].currency", "RUB")
						.param("cashBalances[0].amount", "1000")
						.param("positions[0].instrumentId", instrumentId.toString())
						.param("positions[0].quantity", "")
						.param("positions[0].valuationUnitPrice", "10"))
				.andExpect(status().isOk())
				.andExpect(view().name("opening-snapshot"))
				.andExpect(model().attribute("errorCode", "OPENING_SNAPSHOT_POSITION_INVALID"));
	}

	@Test
	void roundedCashZero_showsDomainErrorNotDataConflict() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID accountId = createAccount("UI round cash " + suffix, "OTHER", "RUB");

		mockMvc.perform(post("/accounts/{id}/opening-snapshot", accountId)
						.param("effectiveAtLocal", "2026-01-01T00:00:00")
						.param("cashBalances[0].currency", "RUB")
						.param("cashBalances[0].amount", "0.004")
						.param("positions[0].instrumentId", "")
						.param("positions[0].quantity", "")
						.param("positions[0].valuationUnitPrice", ""))
				.andExpect(status().isOk())
				.andExpect(view().name("opening-snapshot"))
				.andExpect(model().attribute("errorCode", "OPENING_SNAPSHOT_CASH_INVALID"))
				.andExpect(content().string(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("DATA_CONFLICT")
				)));
	}

	private void putSnapshot(UUID accountId, String json) throws Exception {
		mockMvc.perform(put("/api/accounts/{id}/opening-snapshot", accountId)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json))
				.andExpect(status().isOk());
	}

	private UUID createAccount(String name, String broker, String currency) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/accounts")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"name":"%s","broker":"%s","baseCurrency":"%s"}
								""".formatted(name, broker, currency)))
				.andExpect(status().isCreated())
				.andReturn();
		return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
	}

	private UUID createInstrument(String ticker, String name, String type, String currency) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/instruments")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"ticker":"%s","name":"%s","type":"%s","currency":"%s"}
								""".formatted(ticker, name, type, currency)))
				.andExpect(status().isCreated())
				.andReturn();
		return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
	}
}
