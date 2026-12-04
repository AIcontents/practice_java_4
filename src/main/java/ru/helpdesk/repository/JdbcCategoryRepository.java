package ru.helpdesk.repository;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.helpdesk.domain.Category;

@Repository
public class JdbcCategoryRepository implements CategoryRepository {

    private static final RowMapper<Category> MAPPER =
            (rs, rowNum) -> new Category(rs.getLong("id"), rs.getString("name"));

    private final NamedParameterJdbcTemplate jdbc;

    public JdbcCategoryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Category> findAll() {
        return jdbc.query("SELECT id, name FROM categories ORDER BY id", new MapSqlParameterSource(), MAPPER);
    }

    @Override
    public Optional<Category> findById(long id) {
        List<Category> rows = jdbc.query(
                "SELECT id, name FROM categories WHERE id = :id", new MapSqlParameterSource("id", id), MAPPER);
        return rows.stream().findFirst();
    }

    @Override
    public Category insert(String name) {
        Long id = jdbc.queryForObject(
                "INSERT INTO categories (name) VALUES (:name) RETURNING id",
                new MapSqlParameterSource("name", name),
                Long.class);
        return new Category(Objects.requireNonNull(id), name);
    }
}
