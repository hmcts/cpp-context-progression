package uk.gov.moj.cpp.progression.aggregate.helper;

import uk.gov.moj.cpp.progression.domain.helper.ApplicationTypeCodes;

@SuppressWarnings({"squid:S1118"})
public class ApplicationTypeConstants {
    // Application Type IDs
    public static final String APP_TYPE_APPEAL_AGAINST_CONVICTION_ID = ApplicationTypeCodes.APPEAL_AGAINST_CONVICTION_CODE;//Appeal against Conviction
    public static final String APP_TYPE_APPEAL_AGAINST_SENTENCE_ID = ApplicationTypeCodes.APPEAL_AGAINST_SENTENCE_CODE;//Appeal against Sentence
    public static final String APP_TYPE_APPEAL_AGAINST_CONVICTION_AND_SENTENCE_ID = ApplicationTypeCodes.APPEAL_AGAINST_CONVICTION_AND_SENTENCE_CODE;//Appeal against Conviction and sentence
    public static final String APP_TYPE_STATUTORY_DECLARATION_ID = ApplicationTypeCodes.STATUTORY_DECLARATION_CODE;//Statutory Declaration
    public static final String APP_TYPE_REOPEN_CASE_ID = ApplicationTypeCodes.REOPEN_CASE_CODE;//Re-Open
    public static final String APP_TYPE_BREACH_COMMUNITY_ORDER_ID = "CJ03510";//Failing to comply with the requirements of a community order
    public static final String APP_TYPE_BREACH_COMMUNITY_ORDER_ID_2 = "SE20501";//Failing to comply with the requirements of a community order
    public static final String APP_TYPE_BREACH_ENGAGEMENT_SUPPORT_ORDER_ID = "SO59501";//Failing to comply with the requirements of an engagement and support order
    public static final String APP_TYPE_BREACH_YRO_INTENSIVE_ID = "CJ08521";//Failing to comply with the requirements of a youth rehabilitation order with intensive supervision and surveillance
    public static final String APP_TYPE_BREACH_YRO_ID = "CJ08507";//Failing to comply with the requirements of a youth rehabilitation order
    public static final String APP_TYPE_BREACH_YRO_ID_2 = "SE20517";//Failing to comply with the requirements of a youth rehabilitation order
    public static final String APP_TYPE_BREACH_REPARATION_ORDER_ID = "PC00595";//Failing to comply with a reparation order
    public static final String APP_TYPE_CONFISCATION_ORDER_ID = "PC02541";//Application for confiscation order in the Crown Court
    public static final String FAIL_TO_COMPLY_WITH_SUPERVISION_REQUIREMENTS = "PC00700";//Fail to comply the supervision requirements of a detention and training order
    public static final String FAIL_TO_COMPLY_WITH_SUPERVISION_REQUIREMENTS_2 = "SE20537";//Fail to comply the supervision requirements of a detention and training order
    public static final String FAIL_TO_COMPLY_WITH_YOUTH_REHABILITATION_REQUIREMENTS = "CJ08514";//Failing to comply with the requirements of a youth rehabilitation order with fostering
    public static final String FAIL_TO_COMPLY_WITH_YOUTH_REHABILITATION_REQUIREMENTS_2 = "SE20530";//Failing to comply with the requirements of a youth rehabilitation order with fostering
    public static final String FAIL_TO_COMPLY_WITH_POST_CUSTODIAL_SUPERVISION_REQUIREMENTS = "CJ03524";//Failed to comply with the requirements of post-custodial supervision
    public static final String FAIL_TO_COMPLY_WITH_COMMUNITY_REQUIREMENTS = "CJ03506";//Failing to comply with the community requirements of a suspended sentence order
    public static final String FAIL_TO_COMPLY_WITH_COMMUNITY_REQUIREMENTS_2 = "SE20502";//Failing to comply with the community requirements of a suspended sentence order
}