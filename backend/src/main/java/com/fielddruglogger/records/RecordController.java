package com.fielddruglogger.records;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.fielddruglogger.security.CurrentUser;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/** Submitting tests, history, corrections, verification. */
@RestController
public class RecordController {

    private final TestSubmissionService submissions;
    private final CorrectionService corrections;
    private final VerifyService verifier;
    private final PendingAnalysisWorker worker;
    private final RecordRepository records;
    private final RecordAccess access;
    private final SigningKeys keys;
    private final ObjectMapper json;

    public RecordController(TestSubmissionService submissions, CorrectionService corrections,
                            VerifyService verifier, PendingAnalysisWorker worker, RecordRepository records,
                            RecordAccess access, SigningKeys keys, ObjectMapper json) {
        this.submissions = submissions;
        this.corrections = corrections;
        this.verifier = verifier;
        this.worker = worker;
        this.records = records;
        this.access = access;
        this.keys = keys;
        this.json = json;
    }

    // ------------------------------------------------------------- submit

    /** multipart/form-data: "photo" = the image file, "data" = JSON (TestSubmissionService.NewTest). */
    @PostMapping(path = "/api/tests", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ObjectNode submit(@AuthenticationPrincipal CurrentUser me,
                             @RequestPart("photo") MultipartFile photo,
                             @RequestPart("data") TestSubmissionService.NewTest data) throws IOException {
        return viewOne(submissions.submit(me, data, photo.getBytes()), false);
    }

    // ------------------------------------------------------------ history

    @GetMapping("/api/records")
    public Map<String, Object> search(@AuthenticationPrincipal CurrentUser me,
                                      @RequestParam(required = false) String caseRef,
                                      @RequestParam(required = false) String profileId,
                                      @RequestParam(required = false) String result,
                                      @RequestParam(required = false) UUID operatorId,
                                      @RequestParam(required = false) Instant from,
                                      @RequestParam(required = false) Instant to,
                                      @RequestParam(defaultValue = "true") boolean latestOnly,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "20") int size) {
        int pageSize = Math.clamp(size, 1, 100);
        int pageNo = Math.max(page, 0);
        var filter = new RecordRepository.SearchFilter(blank(caseRef), blank(profileId), blank(result),
                operatorId, from, to, RecordAccess.seesEverything(me) ? null : me.id(), latestOnly);
        // One extra row tells us whether there is another page.
        List<TestRecord> rows = records.search(filter, pageSize + 1, pageNo * pageSize);
        List<TestRecord> found = rows.subList(0, Math.min(rows.size(), pageSize));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("page", pageNo);
        out.put("size", pageSize);
        out.put("hasMore", rows.size() > pageSize);
        List<ObjectNode> items = views(found);
        items.forEach(v -> v.remove("cvOutput"));    // details are in GET /api/records/{id}
        out.put("items", items);
        return out;
    }

    @GetMapping("/api/records/{id}")
    public ObjectNode get(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        TestRecord r = access.load(me, id);
        return viewOne(r, !records.amendedAmong(List.of(r.recordId)).isEmpty());
    }

    /** Every entry of the test (original, corrections, analysis), oldest first, plus the retry status if queued. */
    @GetMapping("/api/records/{id}/history")
    public Map<String, Object> history(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        TestRecord r = access.load(me, id);
        List<TestRecord> entries = records.history(r.rootRecordId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("testId", r.rootRecordId);
        out.put("entries", views(entries));
        out.put("pendingAnalysis", records.pending(r.rootRecordId).orElse(null));
        return out;
    }

    /** The original photo of the test this entry belongs to. */
    @GetMapping("/api/records/{id}/image")
    public ResponseEntity<byte[]> image(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        TestRecord r = access.load(me, id);
        var image = records.image(r.rootRecordId).orElseThrow(RecordAccess::notFound);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.noStore())        // evidence: don't leave copies in caches
                .header("X-Content-SHA256", image.sha256())
                .body(image.data());
    }

    // -------------------------------------------------------- corrections

    @PostMapping("/api/records/{id}/corrections")
    @ResponseStatus(HttpStatus.CREATED)
    public ObjectNode correct(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id,
                              @RequestBody CorrectionService.Correction body) {
        return viewOne(corrections.correct(me, id, body), false);
    }

    // ------------------------------------------------------- verification

    /** SUPERVISOR / ADMIN (SecurityConfig). fromSeq = 1 checks the whole chain. */
    @GetMapping("/api/records/verify")
    public VerifyService.Report verifyChain(@RequestParam(defaultValue = "1") long fromSeq) {
        return verifier.verifyChain(Math.max(fromSeq, 1));
    }

    @GetMapping("/api/records/{id}/verify")
    public VerifyService.Report verifyEntry(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id) {
        return verifier.verifyEntry(access.load(me, id));
    }

    /** Public keys, so anyone can check signatures independently. No login needed. */
    @GetMapping("/api/keys")
    public Map<String, Object> keys() {
        return Map.of("algorithm", "Ed25519", "activeKeyId", keys.activeKeyId(), "publicKeys", keys.publicKeysPem());
    }

    /** ADMIN: run the retry queue now instead of waiting for the next interval. */
    @PostMapping("/api/admin/analysis/retry")
    public Map<String, Object> retryNow() {
        return Map.of("finished", worker.runOnce());
    }

    // ------------------------------------------------------------ helpers

    private List<ObjectNode> views(List<TestRecord> entries) {
        List<UUID> ids = entries.stream().map(e -> e.recordId).toList();
        Set<UUID> amended = Set.copyOf(records.amendedAmong(ids));
        Map<UUID, RecordRepository.People> people = people(ids);
        return entries.stream().map(e -> view(e, amended.contains(e.recordId), people)).toList();
    }

    private ObjectNode viewOne(TestRecord r, boolean amended) {
        return view(r, amended, people(List.of(r.recordId)));
    }

    private Map<UUID, RecordRepository.People> people(List<UUID> ids) {
        return records.peopleFor(ids).stream()
                .collect(Collectors.toMap(RecordRepository.People::recordId, p -> p));
    }

    /** The stored entry plus display-only fields (amended, operatorName, testedByName), which are not signed. */
    private ObjectNode view(TestRecord r, boolean amended, Map<UUID, RecordRepository.People> people) {
        ObjectNode v = json.valueToTree(r);
        v.put("amended", amended);
        RecordRepository.People p = people.get(r.recordId);
        v.put("operatorName", p == null ? null : p.operatorName());
        v.put("testedByName", p == null ? null : p.testedByName());
        return v;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
