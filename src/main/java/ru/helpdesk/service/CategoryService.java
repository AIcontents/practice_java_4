package ru.helpdesk.service;

import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.helpdesk.domain.Category;
import ru.helpdesk.error.BusinessException;
import ru.helpdesk.error.ErrorCode;
import ru.helpdesk.repository.CategoryRepository;

/** Справочник категорий заявок. */
@Service
public class CategoryService {

    private final CategoryRepository categories;

    public CategoryService(CategoryRepository categories) {
        this.categories = categories;
    }

    @Transactional(readOnly = true)
    public List<Category> list() {
        return categories.findAll();
    }

    @Transactional
    public Category create(String name) {
        if (name == null || name.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Название категории обязательно");
        }
        String normalized = name.strip();
        try {
            return categories.insert(normalized);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(
                    ErrorCode.DUPLICATE_CATEGORY, "Категория '%s' уже существует".formatted(normalized));
        }
    }
}
