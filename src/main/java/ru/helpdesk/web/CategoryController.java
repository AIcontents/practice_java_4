package ru.helpdesk.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.helpdesk.domain.Category;
import ru.helpdesk.service.CategoryService;
import ru.helpdesk.web.dto.CategoryResponse;
import ru.helpdesk.web.dto.CreateCategoryRequest;

@RestController
@RequestMapping("/api/categories")
@Tag(name = "Категории", description = "Справочник категорий заявок")
public class CategoryController {

    private final CategoryService service;

    public CategoryController(CategoryService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Список категорий")
    public List<CategoryResponse> list() {
        return service.list().stream().map(CategoryResponse::from).toList();
    }

    @PostMapping
    @Operation(summary = "Добавить категорию (409 - такая категория уже есть)")
    public ResponseEntity<CategoryResponse> create(@Valid @RequestBody CreateCategoryRequest request) {
        Category created = service.create(request.name());
        return ResponseEntity.created(URI.create("/api/categories/" + created.id()))
                .body(CategoryResponse.from(created));
    }
}
