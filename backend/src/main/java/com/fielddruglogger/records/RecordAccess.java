package com.fielddruglogger.records;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.fielddruglogger.security.CurrentUser;
import com.fielddruglogger.users.Role;

/**
 * Who may see which tests (decision 25): operators see the tests they ran
 * (including corrections and analysis entries added to them by others);
 * supervisors and admins see everything.
 */
@Component
public class RecordAccess {

    private final RecordRepository records;

    public RecordAccess(RecordRepository records) {
        this.records = records;
    }

    public static boolean seesEverything(CurrentUser me) {
        return me.role() == Role.SUPERVISOR || me.role() == Role.ADMIN;
    }

    /** The entry, if it exists and this user may see it; otherwise 404 (not 403: don't confirm it exists). */
    public TestRecord load(CurrentUser me, UUID recordId) {
        TestRecord r = records.find(recordId).orElseThrow(RecordAccess::notFound);
        if (!seesEverything(me) && !me.id().equals(testOperator(r))) {
            throw notFound();
        }
        return r;
    }

    /** The operator who ran the original test this entry belongs to. */
    public UUID testOperator(TestRecord r) {
        if (r.rootRecordId == null || r.rootRecordId.equals(r.recordId)) {
            return r.operatorId;
        }
        return records.find(r.rootRecordId).map(root -> root.operatorId).orElse(null);
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "No such record");
    }
}
