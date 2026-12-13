package com.geomonitor.spreadsheet.controller;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.common.constants.SpreadsheetConstants;
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.QuestionSource;
import com.geomonitor.knowledge.dto.FactRequest;
import com.geomonitor.knowledge.service.KnowledgeService;
import com.geomonitor.question.dto.QuestionRequest;
import com.geomonitor.question.service.QuestionService;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.spreadsheet.dto.ImportSummary;
import com.geomonitor.spreadsheet.dto.RowError;

@RestController
@RequestMapping("/api/v1/brands/{brandId}/spreadsheets")
@Profile("mysql")
public class SpreadsheetController {
    private final AuthService auth;
    private final KnowledgeService knowledge;
    private final QuestionService questions;

    public SpreadsheetController(AuthService auth,KnowledgeService knowledge,QuestionService questions) {
        this.auth=auth;
        this.knowledge=knowledge;
        this.questions=questions;
    }

    @GetMapping("/knowledge")
    public ResponseEntity<byte[]> exportFacts(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId) throws IOException {
        var data=knowledge.overview(auth.current(jwt),brandId).stream()
                .map(f->List.of(f.factContent(),empty(f.evidenceUrl()))).toList();
        return data("knowledge.xlsx",SpreadsheetConstants.KNOWLEDGE_HEADERS,data);
    }

    @GetMapping("/questions")
    public ResponseEntity<byte[]> exportQuestions(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId) throws IOException {
        var data=questions.list(auth.current(jwt),brandId).stream().map(q->List.of(q.category(),q.userPerspective(),
                q.intentType(),q.questionText(),empty(q.standardAnswer()),q.priority())).toList();
        return data("questions.xlsx",SpreadsheetConstants.QUESTION_HEADERS,data);
    }

    @PostMapping(value="/knowledge",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportSummary importFacts(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId,
                                     @RequestParam MultipartFile file) throws IOException {
        var actor=auth.current(jwt);
        requireWriter(actor);
        knowledge.list(actor,brandId);
        return read(file,SpreadsheetConstants.KNOWLEDGE_HEADERS,row -> knowledge.create(actor,brandId,
                new FactRequest(cell(row,0),cell(row,1),null,null)));
    }

    @PostMapping(value="/questions",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportSummary importQuestions(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId,
                                         @RequestParam MultipartFile file) throws IOException {
        var actor=auth.current(jwt);
        requireWriter(actor);
        questions.list(actor,brandId);
        return read(file,SpreadsheetConstants.QUESTION_HEADERS,row -> questions.create(actor,brandId,new QuestionRequest(
                cell(row,0),cell(row,1),cell(row,2),cell(row,3),cell(row,4),cell(row,5),QuestionSource.IMPORT.name(),List.of())));
    }

    private ImportSummary read(MultipartFile file,List<String> headers,Consumer<Row> insert) throws IOException {
        if (file.isEmpty() || file.getSize()>5*1024*1024) throw invalid("请选择不超过 5 MB 的 XLSX 文件");
        try (var workbook=new XSSFWorkbook(file.getInputStream())) {
            var sheet=workbook.getSheetAt(0);
            var header=sheet.getRow(0);
            if (header==null || sheet.getLastRowNum()>500) throw invalid("导入文件须使用模板且不超过 500 条");
            for (int i=0;i<headers.size();i++) {
                if (!headers.get(i).equals(cell(header,i))) throw invalid("列标题与模板不一致");
            }
            int inserted=0;
            List<RowError> errors=new ArrayList<>();
            for (int i=1;i<=sheet.getLastRowNum();i++) {
                var row=sheet.getRow(i);
                if (row==null || row.getPhysicalNumberOfCells()==0) continue;
                try {
                    insert.accept(row);
                    inserted++;
                } catch (ResponseStatusException e) {
                    if (e.getStatusCode()!=HttpStatus.BAD_REQUEST) throw e;
                    errors.add(new RowError(i+1,e.getReason()));
                }
            }
            return new ImportSummary(inserted,errors);
        } catch (org.apache.poi.ooxml.POIXMLException | IllegalArgumentException e) {
            throw invalid("文件不是可读取的 XLSX 工作簿");
        }
    }

    private ResponseEntity<byte[]> data(String filename,List<String> header,List<List<String>> values) throws IOException {
        try (var workbook=new XSSFWorkbook();var output=new ByteArrayOutputStream()) {
            var sheet=workbook.createSheet("GEO");
            populate(sheet.createRow(0),header);
            for (int i=0;i<values.size();i++) populate(sheet.createRow(i+1),values.get(i));
            workbook.write(output);
            return ResponseEntity.ok().contentType(MediaType.parseMediaType(SpreadsheetConstants.XLSX_MEDIA_TYPE))
                    .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename="+filename).body(output.toByteArray());
        }
    }

    private static void populate(Row row,List<String> values) {
        for (int i=0;i<values.size();i++) row.createCell(i).setCellValue(values.get(i));
    }

    private static String cell(Row row,int index) {
        var value=row.getCell(index);
        if (value==null || value.getCellType()==CellType.BLANK) return "";
        if (value.getCellType()!=CellType.STRING) throw invalid("请使用文本单元格");
        return value.getStringCellValue().strip();
    }

    private static String empty(String value) {
        return value==null ? "" : value;
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);
    }

    private static void requireWriter(AuthService.Viewer actor) {
        if (!EnumCodes.contains(actor.role(), EnterpriseRole.ENTERPRISE_ADMIN, EnterpriseRole.OPERATOR)) throw AuthService.forbidden();
    }
}
