package com.helpdesk.admin.controller;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.catalog.dto.CategoryDto;
import com.helpdesk.catalog.dto.CategoryUpsertRequest;
import com.helpdesk.catalog.service.CategoryService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/categories")
@SecurityRequirement(name = "bearerAuth")
public class AdminCategoryController {

	private final CategoryService categoryService;

	public AdminCategoryController(CategoryService categoryService) {
		this.categoryService = categoryService;
	}

	@GetMapping
	public List<CategoryDto> list() {
		return categoryService.tree(true);
	}

	@PostMapping
	public ResponseEntity<CategoryDto> create(@AuthenticationPrincipal AuthUser actor,
			@RequestBody CategoryUpsertRequest request) {
		CategoryDto created = categoryService.create(actor, request);
		return ResponseEntity.created(URI.create("/api/admin/categories/" + created.id())).body(created);
	}

	@PutMapping("/{id}")
	public CategoryDto update(@AuthenticationPrincipal AuthUser actor, @PathVariable("id") Long id,
			@RequestBody CategoryUpsertRequest request) {
		return categoryService.update(actor, id, request);
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthUser actor, @PathVariable("id") Long id) {
		categoryService.delete(actor, id);
		return ResponseEntity.noContent().build();
	}
}
