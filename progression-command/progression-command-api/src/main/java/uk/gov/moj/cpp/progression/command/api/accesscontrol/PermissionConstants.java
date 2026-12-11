package uk.gov.moj.cpp.progression.command.api.accesscontrol;

import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
public class PermissionConstants {
    static final String COTR_DEFENCE_ACCESS = "defence-access";
    static final String COTR_COURTS_ACCESS = "courts-access";
    static final String COTR = "COTR";
    static final String OBJECT = "object";
    static final String ACTION = "action";
    private static final String CREATE_ACTION = "Create";
    private static final String DELETE_ACTION = "Delete";
    private static final String OBJECT_CASE = "Case";
    private static final String OBJECT_COURT_DOCUMENT = "CourtDocument";
    // grant access to bulk case management (static data patch CAD-1844, BULK_CASE_MANAGEMENT GrantAccess)
    private static final String OBJECT_BULK_CASE_MANAGEMENT = "BULK_CASE_MANAGEMENT";
    private static final String GRANT_ACCESS_ACTION = "GrantAccess";


    private PermissionConstants() {
    }

    public static String[] createCotrPermissions() {
        return new String[]{createObjectBuilder().add(OBJECT, COTR).add(ACTION, COTR_DEFENCE_ACCESS).build().toString(),
                createObjectBuilder().add(OBJECT, COTR).add(ACTION, COTR_COURTS_ACCESS).build().toString()};
    }

    public static String[] archivePermissions() {
        return new String[]{
                createObjectBuilder().add(OBJECT, COTR).add(ACTION, COTR_COURTS_ACCESS).build().toString(),
        };
    }

    public static String[] serveDefendantCotrPermissions() {
        return new String[]{createObjectBuilder().add(OBJECT, COTR).add(ACTION, COTR_DEFENCE_ACCESS).build().toString(),
                createObjectBuilder().add(OBJECT, COTR).add(ACTION, COTR_COURTS_ACCESS).build().toString()};
    }

    public static String[] changeDefendantsCotrPermissions() {
        return new String[]{
                createObjectBuilder().add(OBJECT, COTR).add(ACTION, COTR_DEFENCE_ACCESS).build().toString(),
                createObjectBuilder().add(OBJECT, COTR).add(ACTION, COTR_COURTS_ACCESS).build().toString()};
    }
    
    public static String[] addFurtherInfoDefenceCotrPermissions() {
        return new String[]{
                createObjectBuilder().add(OBJECT, COTR).add(ACTION, COTR_DEFENCE_ACCESS).build().toString(),
                createObjectBuilder().add(OBJECT, COTR).add(ACTION, COTR_COURTS_ACCESS).build().toString()};
    }

    public static String[] updateReviewNotesPermissions() {
        return new String[] {
                createObjectBuilder().add(OBJECT, COTR).add(ACTION, COTR_COURTS_ACCESS).build().toString()
        };
    }

    public static String[] getCaseCreatePermission() {
        return new String[]{
                createObjectBuilder().add(OBJECT, OBJECT_CASE).add(ACTION, CREATE_ACTION).build().toString(),
        };
    }

    public static String[] getUsersForCourtProceedingsForApplication() {
        return new String[]{"Court Clerks", "Crown Court Admin", "Listing Officers", "Court Administrators", "Legal Advisers", "System Users", "Probation Admin", "Court Associate", "NCES"};
    }

    public static String[] getDeleteCourtDocumentPermission() {
        return new String[]{
                createObjectBuilder().add(OBJECT, OBJECT_COURT_DOCUMENT).add(ACTION, DELETE_ACTION).build().toString(),
        };
    }

    /**
     * Who may move cases from a group into a new group (move-group-cases): users granted access to
     * bulk case management, the same permission as removing a case from a group.
     */
    public static String[] moveGroupCasesPermissions() {
        return removeCaseFromGroupCasesPermissions();
    }

    /**
     * Who may remove a case from a group (remove-case-from-group-cases): users granted access to
     * bulk case management. Case management sends the calling user, so the user's own permission
     * is checked, not their group.
     */
    public static String[] removeCaseFromGroupCasesPermissions() {
        return new String[]{
                createObjectBuilder().add(OBJECT, OBJECT_BULK_CASE_MANAGEMENT).add(ACTION, GRANT_ACCESS_ACTION).build().toString(),
        };
    }
}
