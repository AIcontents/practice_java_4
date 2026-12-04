package ru.helpdesk.repository;

import java.util.List;
import java.util.Optional;
import ru.helpdesk.domain.Category;

/** Хранилище справочника категорий. */
public interface CategoryRepository {

    List<Category> findAll();

    Optional<Category> findById(long id);

    /** Добавляет категорию; при нарушении уникальности названия бросает DuplicateKeyException. */
    Category insert(String name);
}
