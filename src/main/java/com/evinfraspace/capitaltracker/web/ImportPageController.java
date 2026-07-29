package com.evinfraspace.CapitalTracker.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.evinfraspace.CapitalTracker.account.BrokerAccountService;
import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operationimport.GenericJsonImportAdapter;
import com.evinfraspace.CapitalTracker.operationimport.ImportBatchStatus;
import com.evinfraspace.CapitalTracker.operationimport.OperationImportService;
import com.evinfraspace.CapitalTracker.operationimport.dto.ImportBatchResponse;
import com.evinfraspace.CapitalTracker.operationimport.dto.ImportPreviewRequest;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import tools.jackson.databind.ObjectMapper;

@Controller
@RequestMapping("/imports")
public class ImportPageController {

	private static final long MAX_UPLOAD_BYTES = 2L * 1024 * 1024;
	private static final int RECENT_BATCHES = 20;

	private final OperationImportService importService;
	private final BrokerAccountService accountService;
	private final ObjectMapper objectMapper;
	private final Validator validator;

	public ImportPageController(
			OperationImportService importService,
			BrokerAccountService accountService,
			ObjectMapper objectMapper,
			Validator validator
	) {
		this.importService = importService;
		this.accountService = accountService;
		this.objectMapper = objectMapper;
		this.validator = validator;
	}

	@GetMapping
	public String page(
			@RequestParam(required = false) UUID batchId,
			@RequestParam(required = false) UUID accountId,
			Model model
	) {
		prepare(model, accountId);
		if (batchId != null) {
			try {
				model.addAttribute("preview", importService.getById(batchId));
			}
			catch (DomainException ex) {
				model.addAttribute("errorMessage", ex.getMessage());
				model.addAttribute("errorCode", ex.getCode());
			}
		}
		return "imports";
	}

	@PostMapping("/preview")
	public String preview(
			@RequestParam UUID accountId,
			@RequestParam("file") MultipartFile file,
			Model model,
			RedirectAttributes redirectAttributes
	) {
		try {
			// HTML upload always creates GENERIC_JSON; source is server-assigned only.
			ImportPreviewRequest request = parseUpload(accountId, file);
			ImportBatchResponse preview = importService.preview(GenericJsonImportAdapter.toNormalized(request));
			redirectAttributes.addAttribute("batchId", preview.id());
			redirectAttributes.addAttribute("accountId", accountId);
			redirectAttributes.addFlashAttribute("successMessage", "Предварительная проверка выполнена");
			return "redirect:/imports";
		}
		catch (DomainException ex) {
			prepare(model, accountId);
			model.addAttribute("errorMessage", ex.getMessage());
			model.addAttribute("errorCode", ex.getCode());
			return "imports";
		}
	}

	@PostMapping("/confirm")
	public String confirm(
			@RequestParam UUID batchId,
			@RequestParam(required = false) UUID accountId,
			Model model,
			RedirectAttributes redirectAttributes
	) {
		try {
			ImportBatchResponse result = importService.confirm(batchId);
			redirectAttributes.addAttribute("batchId", batchId);
			if (accountId != null) {
				redirectAttributes.addAttribute("accountId", accountId);
			}
			if (result.status() == ImportBatchStatus.CONFIRMED) {
				redirectAttributes.addFlashAttribute(
						"successMessage",
						"Импорт подтверждён: сохранено " + result.importedItems()
								+ ", пропущено дублей " + result.skippedDuplicates()
				);
			}
			else {
				redirectAttributes.addFlashAttribute(
						"errorMessage",
						result.errorMessage() != null
								? result.errorMessage()
								: "Импорт не подтверждён: есть ошибки или конфликты"
				);
				redirectAttributes.addFlashAttribute("errorCode", result.errorCode());
			}
			return "redirect:/imports";
		}
		catch (DomainException ex) {
			prepare(model, accountId);
			model.addAttribute("errorMessage", ex.getMessage());
			model.addAttribute("errorCode", ex.getCode());
			try {
				model.addAttribute("preview", importService.getById(batchId));
			}
			catch (DomainException ignored) {
				// batch may be missing
			}
			return "imports";
		}
	}

	@PostMapping("/cancel")
	public String cancel(
			@RequestParam UUID batchId,
			@RequestParam(required = false) UUID accountId,
			RedirectAttributes redirectAttributes
	) {
		importService.cancel(batchId);
		redirectAttributes.addFlashAttribute("successMessage", "Импортная сессия отменена");
		if (accountId != null) {
			redirectAttributes.addAttribute("accountId", accountId);
		}
		return "redirect:/imports";
	}

	private ImportPreviewRequest parseUpload(UUID accountId, MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw DomainExceptions.invalidImportFile("JSON file is required");
		}
		if (file.getSize() > MAX_UPLOAD_BYTES) {
			throw DomainExceptions.invalidImportFile("File exceeds maximum size of 2MB");
		}
		String filename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
		String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
		boolean jsonName = filename.toLowerCase(Locale.ROOT).endsWith(".json");
		boolean jsonType = contentType.contains("json") || contentType.equals("application/octet-stream")
				|| contentType.isBlank();
		if (!jsonName && !contentType.contains("json")) {
			throw DomainExceptions.invalidImportFile("Only .json files are accepted");
		}
		if (!jsonName && !jsonType) {
			throw DomainExceptions.invalidImportFile("Unexpected content type: " + contentType);
		}

		try {
			String text = new String(file.getBytes(), StandardCharsets.UTF_8);
			ImportPreviewRequest parsed = objectMapper.readValue(text, ImportPreviewRequest.class);
			if (parsed.operations() == null || parsed.operations().isEmpty()) {
				throw DomainExceptions.invalidImportFile("JSON must contain a non-empty operations array");
			}
			ImportPreviewRequest request = new ImportPreviewRequest(accountId, parsed.operations());
			validateRequest(request);
			return request;
		}
		catch (DomainException ex) {
			throw ex;
		}
		catch (IOException | RuntimeException ex) {
			throw DomainExceptions.invalidImportFile(
					"Invalid JSON: " + (ex.getMessage() == null ? "parse error" : ex.getMessage())
			);
		}
	}

	private void validateRequest(ImportPreviewRequest request) {
		Set<ConstraintViolation<ImportPreviewRequest>> violations = validator.validate(request);
		if (violations.isEmpty()) {
			return;
		}
		String message = violations.stream()
				.sorted(Comparator.comparing(v -> v.getPropertyPath().toString()))
				.map(v -> v.getPropertyPath() + ": " + v.getMessage())
				.collect(Collectors.joining("; "));
		throw DomainExceptions.invalidImportFile(message);
	}

	private void prepare(Model model, UUID accountId) {
		model.addAttribute("accounts", accountService.findAll());
		model.addAttribute("selectedAccountId", accountId);
		model.addAttribute("selectedSource", OperationSource.GENERIC_JSON);
		model.addAttribute(
				"batches",
				importService.searchSummaries(accountId, null, null, null, null, PageRequest.of(0, RECENT_BATCHES))
						.getContent()
		);
	}
}
