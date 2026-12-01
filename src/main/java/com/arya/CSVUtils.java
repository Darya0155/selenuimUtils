package com.arya;

import com.opencsv.CSVReader;
import com.opencsv.CSVWriter;
import com.opencsv.bean.CsvBindByName;
import com.opencsv.bean.CsvToBeanBuilder;
import com.opencsv.exceptions.CsvValidationException;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;

public final class CSVUtils {
    private static final List<String> REQUIRED_HEADERS =
            List.of("step", "action", "locatortype", "locator", "value", "enabled");

    private CSVUtils() {
    }

    public static List<AutomationStep> readSteps(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            return readSteps(input);
        }
    }

    public static List<AutomationStep> readSteps(InputStream input) throws IOException {
        String csv;
        try (input) {
            csv = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        List<Integer> rowNumbers = new ArrayList<>();
        StringWriter beanCsvOutput = new StringWriter();
        try (CSVReader reader = new CSVReader(new StringReader(csv))) {
            try (CSVWriter beanCsvWriter = new CSVWriter(beanCsvOutput)) {
                String[] headerRow = reader.readNext();
                if (headerRow == null) {
                    throw new IOException("The steps CSV is empty.");
                }
                beanCsvWriter.writeNext(headerRow);

                Map<String, Integer> columns = new HashMap<>();
                for (int i = 0; i < headerRow.length; i++) {
                    String name = headerRow[i].trim().toLowerCase(Locale.ROOT);
                    if (columns.put(name, i) != null) {
                        throw new IOException("Duplicate CSV column: " + name);
                    }
                }
                for (String required : REQUIRED_HEADERS) {
                    if (!columns.containsKey(required)) {
                        throw new IOException("Missing required CSV column: " + required);
                    }
                }

                String[] row;
                int rowNumber = 1;
                while ((row = reader.readNext()) != null) {
                    rowNumber++;
                    if (row.length == 1 && row[0].isBlank()) {
                        continue;
                    }
                    if (row.length != headerRow.length) {
                        throw new IOException("CSV row " + rowNumber + " has " + row.length
                                + " columns; expected " + headerRow.length + ".");
                    }
                    rowNumbers.add(rowNumber);
                    beanCsvWriter.writeNext(row);
                }
            }
        } catch (CsvValidationException e) {
            throw new IOException("Could not parse the steps CSV.", e);
        }

        try {
            List<StepRow> rows;
            try (CSVReader beanReader = new CSVReader(
                    new StringReader(beanCsvOutput.toString()))) {
                rows = new CsvToBeanBuilder<StepRow>(beanReader)
                        .withType(StepRow.class)
                        .withIgnoreLeadingWhiteSpace(true)
                        .build()
                        .parse();
            }
            if (rows.size() != rowNumbers.size()) {
                throw new IOException("Could not match parsed CSV rows to their source rows.");
            }
            List<AutomationStep> steps = IntStream.range(0, rows.size())
                    .mapToObj(index -> {
                        StepRow row = rows.get(index);
                        row.rowNumber = rowNumbers.get(index);
                        return row;
                    })
                    .filter(StepRow::isEnabled)
                    .map(StepRow::toAutomationStep)
                    .toList();

            if (steps.isEmpty()) {
                throw new IOException("The steps CSV contains no enabled steps.");
            }
            return steps;
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        } catch (RuntimeException e) {
            throw new IOException("Could not parse the steps CSV.", e);
        }
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    public static class StepRow {
        @CsvBindByName(column = "step")
        private String step;

        @CsvBindByName(column = "action")
        private String action;

        @CsvBindByName(column = "locatortype")
        private String locatorType;

        @CsvBindByName(column = "locator")
        private String locator;

        @CsvBindByName(column = "value")
        private String value;

        @CsvBindByName(column = "enabled")
        private String enabled;

        private int rowNumber;

        private boolean isEnabled() {
            String enabledValue = clean(enabled);
            if (enabledValue.isBlank() || enabledValue.equalsIgnoreCase("true")) {
                return true;
            }
            if (enabledValue.equalsIgnoreCase("false")) {
                return false;
            }
            throw new IllegalArgumentException("CSV row " + rowNumber
                    + " has invalid enabled value '" + enabledValue + "'; use true or false.");
        }

        private AutomationStep toAutomationStep() {
            String stepName = clean(step);
            String normalizedAction = clean(action);
            if (stepName.isBlank() || normalizedAction.isBlank()) {
                throw new IllegalArgumentException("CSV row " + rowNumber
                        + " must include a step name and action.");
            }
            return new AutomationStep(
                    rowNumber,
                    stepName,
                    normalizedAction.toLowerCase(Locale.ROOT),
                    clean(locatorType).toLowerCase(Locale.ROOT),
                    clean(locator),
                    clean(value));
        }
    }

    public record AutomationStep(
            int rowNumber,
            String name,
            String action,
            String locatorType,
            String locator,
            String value) {
    }
}
