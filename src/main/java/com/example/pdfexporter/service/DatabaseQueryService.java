package com.example.pdfexporter.service;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.util.List;

/**
 * Service to execute dynamic database queries without any static table or column dependencies.
 * Converts ResultSet rows dynamically into List&lt;JsonObject&gt;.
 */
@Service
public class DatabaseQueryService {

    private static final Logger log = LoggerFactory.getLogger(DatabaseQueryService.class);

    private final JdbcTemplate jdbcTemplate;

    public DatabaseQueryService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Executes any arbitrary SQL query and maps rows dynamically into a List of Gson JsonObject instances.
     * Column names and types are derived dynamically at runtime using ResultSetMetaData.
     *
     * @param sqlQuery The SQL SELECT query to execute.
     * @param params   Optional query parameters for prepared statements.
     * @return List of JsonObject where each object represents a single row.
     */
    public List<JsonObject> executeQuery(String sqlQuery, Object... params) {
        log.info("Executing dynamic database query: {}", sqlQuery);

        RowMapper<JsonObject> rowMapper = (ResultSet rs, int rowNum) -> {
            JsonObject jsonObject = new JsonObject();
            ResultSetMetaData metaData = rs.getMetaData();
            int columnCount = metaData.getColumnCount();

            for (int i = 1; i <= columnCount; i++) {
                // Retrieve column label (handles SQL aliases 'AS col'), fall back to column name
                String columnName = metaData.getColumnLabel(i);
                if (columnName == null || columnName.isBlank()) {
                    columnName = metaData.getColumnName(i);
                }
                columnName = columnName.toLowerCase(); // Clean standardized JSON key

                Object columnValue = rs.getObject(i);

                if (columnValue == null) {
                    jsonObject.add(columnName, JsonNull.INSTANCE);
                } else if (columnValue instanceof Number number) {
                    jsonObject.addProperty(columnName, number);
                } else if (columnValue instanceof Boolean bool) {
                    jsonObject.addProperty(columnName, bool);
                } else {
                    jsonObject.addProperty(columnName, columnValue.toString());
                }
            }
            return jsonObject;
        };

        List<JsonObject> results = jdbcTemplate.query(sqlQuery, rowMapper, params);
        log.info("Query returned {} records", results.size());
        return results;
    }
}
