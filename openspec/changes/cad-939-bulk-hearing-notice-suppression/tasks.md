# Tasks: CAD-939 bulk civil hearing notice suppression

## Implementation

- [x] `HearingNotificationHelper`: skip bulk civil cases per case
      (`isCivil && (isGroupMaster || isGroupMember)`)
- [x] `HearingConfirmedEventProcessor`: keep CAD-1269's hearing-wide suppression only
      when every case is bulk civil (`isBulkCivilHearing`); mixed hearings go to the helper;
      summons exemption unchanged
- [x] `HearingNotificationHelper`: bulk civil cases do not count towards the ex-parte rule
      (`isExParteRuleCase`); extracted cases keep their own ex-parte rule

## Tests (unit, written first and watched failing)

- [x] `HearingNotificationHelperTest.sendHearingNotifications_NoHearingNoticeForAnyParty_WhenAllCasesInHearingAreBulkCases` (AC1–AC4)
- [x] `HearingNotificationHelperTest.sendHearingNotifications_OnlyExtractedCaseNotified_WhenHearingHasBulkAndExtractedCases` (AC6, AC8)
- [x] `HearingNotificationHelperTest.sendHearingNotifications_EmailToAllRelevantParties_WhenCaseHasBeenExtractedFromBulk` (AC5, AC7, AC9; regression guard)
- [x] `HearingNotificationHelperTest.sendHearingNotifications_EmailToAllRelevantParties_WhenCriminalGroupCase` (civil-only scope)
- [x] `HearingConfirmedEventProcessorTest.shouldNotGenerateOrSendHearingNoticeForBulkCivilCaseEvenWhenNotificationRequested`
      (CAD-1269 test, unchanged, still green)
- [x] `HearingConfirmedEventProcessorTest.shouldLeaveMixedBulkAndExtractedCaseHearingNoticeToThePerCaseCheck`
      (AC8: bulk plus extracted case on one group-proceeding hearing → helper called)
- [x] `HearingNotificationHelperTest.sendHearingNotifications_ExtractedDefendantNotified_WhenBulkCaseOnHearingIsExParte`
      (ex-parte bulk case does not withhold the extracted defendant's copy)
- [x] `HearingNotificationHelperTest.sendHearingNotifications_DefendantNotified_WhenExParteBulkCaseIsLinkedToApplicationButNotOnHearing`
- [x] `HearingNotificationHelperTest.sendHearingNotifications_OnlyProsecutorNotified_WhenExtractedCaseIsExParte`
      (extracted case is a single civil case: its ex-parte rule still applies)
- [x] `progression-event-processor` module suite green

## Still to do

- [x] Integration tests (`BulkCivilHearingNoticeSuppressionIT`). Bulk cases keep the standard group
      fixture's ex-parte offences; the case the tests extract has non ex-parte offences
      (`PreAndPostConditionHelper.initiateCourtProceedingsForGroupCases(..., nonExParteCaseIds)`):
      - bulk civil hearing confirmed with group flags → no hearing notice for any case (AC1, CAD-1269)
      - confirmed hearing without group flags → bulk cases still suppressed per case (CAD-939)
      - bulk hearing holding an extracted case → notice only for the extracted case (AC6, AC8)
      - extracted case's own hearing re-scheduled → amended notice sent (AC5)
      - extracted case listed in a next hearing with inherited group proceedings → notice sent (AC7)
      - bulk civil hearing updated → no amended hearing notice (AC2)
      - bulk case listed in a Case at a Glance ad hoc hearing → no hearing notice (AC4)
      AC5/AC7 reuse the bulk hearing id with only the extracted case in the event.
- [x] Run `BulkCivilHearingNoticeSuppressionIT` against a deployed build of this branch: 7/7 green
      (local cpp-developers-docker, after the ex-parte change; module unit suite 1363 run, 0 failures)
- [x] Decide the ex-parte + bulk interaction: bulk cases excluded, extracted cases keep the rule
- [ ] AC3 end to end (hearing resulted and adjourned → next hearing confirmed) not covered by an IT;
      covered through the hearing-confirmed path (AC1)
- [ ] QA on an environment against AC1–AC9
