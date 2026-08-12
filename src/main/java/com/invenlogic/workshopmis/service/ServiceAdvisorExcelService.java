package com.invenlogic.workshopmis.service;

import com.invenlogic.workshopmis.entity.ServiceAdvisor;
import com.invenlogic.workshopmis.repository.ServiceAdvisorRepository;
import com.invenlogic.workshopmis.util.TsvUtils;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.*;

@Service
public class ServiceAdvisorExcelService {

    private final ServiceAdvisorRepository serviceAdvisorRepository;

    public ServiceAdvisorExcelService(ServiceAdvisorRepository serviceAdvisorRepository) {
        this.serviceAdvisorRepository = serviceAdvisorRepository;
    }

    // Header-name based mapping (falls back to fixed column order 0-3 if no
    // recognizable header row is found), so this keeps working regardless of
    // column order/reordering in the source export.
    public Map<String, Object> importServiceAdvisor(MultipartFile file) throws Exception {

        Map<String, ServiceAdvisor> parsedById = new LinkedHashMap<>();

        try (InputStream is = file.getInputStream();
             Workbook workbook = WorkbookFactory.create(is)) {

            Sheet sheet = workbook.getSheetAt(0);
            java.util.Iterator<Row> rowIterator = sheet.iterator();
            if (!rowIterator.hasNext()) {
                throw new IllegalArgumentException("Excel sheet is empty.");
            }

            Row headerRow = rowIterator.next();
            Map<String, Integer> col = new HashMap<>();
            for (Cell cell : headerRow) {
                String name = getCellValue(cell);
                if (name != null && !name.isBlank()) {
                    col.put(name.trim().toLowerCase(), cell.getColumnIndex());
                }
            }

            // Real export headers: User ID, External Status, USING PERSON, REMARKS, LOCATION, STATION
            Integer idCol = firstMatch(col, "user id", "advisor id", "service advisor id", "advisor#", "id");
            Integer nameCol = firstMatch(col, "using person", "advisor name", "service advisor name", "name");
            Integer branchCol = firstMatch(col, "station", "branch");
            Integer locationCol = firstMatch(col, "location", "branch location", "city", "place");

            // If none of the expected headers were recognized, fall back to the
            // original fixed order (ID, Name, Branch, Location).
            boolean noHeadersRecognized = idCol == null && nameCol == null && branchCol == null && locationCol == null;
            if (noHeadersRecognized) {
                idCol = 0; nameCol = 1; branchCol = 2; locationCol = 3;
            }
            // Advisor ID column is required to process any row - default to
            // column 0 if it specifically wasn't matched by header name.
            if (idCol == null) {
                idCol = 0;
            }

            while (rowIterator.hasNext()) {

                Row row = rowIterator.next();

                String advisorId = getCellValue(row.getCell(idCol));
                if (advisorId == null || advisorId.isBlank()) continue;

                ServiceAdvisor advisor = new ServiceAdvisor();
                advisor.setAdvisorId(advisorId);
                advisor.setAdvisorName(nameCol != null ? getCellValue(row.getCell(nameCol)) : null);
                advisor.setBranch(branchCol != null ? getCellValue(row.getCell(branchCol)) : null);
                // The source export stores this in ALL CAPS (e.g. "INDORE"),
                // inconsistent with the Title Case every other Location
                // filter in this app uses - normalized here the same way
                // every other entity's branch field is normalized at import
                // (see TsvUtils.resolveLocation()).
                advisor.setLocation(locationCol != null ? TsvUtils.toTitleCase(getCellValue(row.getCell(locationCol))) : null);

                parsedById.put(advisorId, advisor);
            }
        }

        // Chunked so a very large file doesn't blow past Postgres/JDBC's
        // ~65,535 bind-parameter limit on a single IN (...) query.
        Map<String, ServiceAdvisor> existingById = new HashMap<>();
        for (List<String> batch : TsvUtils.chunk(new ArrayList<>(parsedById.keySet()), 5000)) {
            for (ServiceAdvisor e : serviceAdvisorRepository.findByAdvisorIdIn(batch)) {
                existingById.put(e.getAdvisorId(), e);
            }
        }

        List<ServiceAdvisor> toSave = new ArrayList<>();
        int newCount = 0;
        int updatedCount = 0;
        int unchangedCount = 0;

        for (ServiceAdvisor parsed : parsedById.values()) {

            ServiceAdvisor existingAdvisor = existingById.get(parsed.getAdvisorId());

            if (existingAdvisor == null) {
                toSave.add(parsed);
                newCount++;
                continue;
            }

            boolean anyFieldChanged =
                    !Objects.equals(existingAdvisor.getAdvisorName(), parsed.getAdvisorName())
                    || !Objects.equals(existingAdvisor.getBranch(), parsed.getBranch())
                    || !Objects.equals(existingAdvisor.getLocation(), parsed.getLocation());

            if (!anyFieldChanged) {
                unchangedCount++;
                continue;
            }

            existingAdvisor.setAdvisorName(parsed.getAdvisorName());
            existingAdvisor.setBranch(parsed.getBranch());
            existingAdvisor.setLocation(parsed.getLocation());

            toSave.add(existingAdvisor);
            updatedCount++;
        }

        serviceAdvisorRepository.saveAll(toSave);

        Map<String, Object> result = new HashMap<>();
        result.put("importedCount", parsedById.size());
        result.put("newCount", newCount);
        result.put("updatedCount", updatedCount);
        result.put("unchangedCount", unchangedCount);
        result.put("skippedCount", 0);
        result.put("skippedRows", Collections.emptyList());
        result.put("message", newCount + " new, " + updatedCount + " updated, " + unchangedCount + " unchanged Service Advisors.");
        return result;
    }

    /** Returns the column index for the first header name (from candidates) that's present in the file. */
    private Integer firstMatch(Map<String, Integer> col, String... candidates) {
        for (String c : candidates) {
            Integer idx = col.get(c);
            if (idx != null) return idx;
        }
        return null;
    }

    private String getCellValue(Cell cell) {
        if (cell == null) return null;
        try {
            // The real export's "Station" column (-> branch) is an Excel
            // formula cell (e.g. IF(E2="INDORE",E2,CONCATENATE("#",E2))) -
            // falling through to cell.toString() below (as every other
            // unrecognized type does) returns the FORMULA TEXT ITSELF for a
            // formula cell, not its computed/displayed result. That's why
            // every one of the 77 real rows ended up with a distinct,
            // useless "IF(E<n>=...)" string in branch instead of a real
            // value - dispatch on the cached (last-computed-by-Excel) result
            // type instead, same idea as reading any other cell type.
            if (cell.getCellType() == CellType.FORMULA) {
                switch (cell.getCachedFormulaResultType()) {
                    case STRING: return cell.getStringCellValue().trim();
                    case NUMERIC: return String.valueOf((long) cell.getNumericCellValue());
                    case BOOLEAN: return String.valueOf(cell.getBooleanCellValue());
                    default: return null;
                }
            }
            if (cell.getCellType() == CellType.STRING) return cell.getStringCellValue().trim();
            if (cell.getCellType() == CellType.NUMERIC) return String.valueOf((long) cell.getNumericCellValue());
            if (cell.getCellType() == CellType.BOOLEAN) return String.valueOf(cell.getBooleanCellValue());
            return cell.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }
}
