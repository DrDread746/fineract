/**
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.fineract.integrationtests.client.feign.tests;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.fineract.client.models.GetLoansLoanIdRepaymentPeriod;
import org.apache.fineract.client.models.GetLoansLoanIdResponse;
import org.apache.fineract.client.models.GetLoansLoanIdStatus;
import org.apache.fineract.client.models.PostLoanProductsRequest;
import org.apache.fineract.integrationtests.client.feign.FeignLoanTestBase;
import org.apache.fineract.integrationtests.client.feign.modules.LoanRequestBuilders;
import org.apache.fineract.integrationtests.client.feign.modules.LoanTestData;
import org.apache.fineract.integrationtests.common.Utils;
import org.junit.jupiter.api.Test;

/**
 * Verifies that the sequence Reschedule -> ReAge -> Reschedule produces a correct repayment schedule.
 */
public class FeignLoanRescheduleAfterReAgeTest extends FeignLoanTestBase {

    @Test
    void testRescheduleAfterReAgeWithDownpayment() {
        runAt("2026-04-21", () -> {
            Long clientId = createClient("21 April 2026");
            Long productId = createLoanProduct(createProgressiveNoInterestWithDownpayment());

            Long loanId = createApproveAndDisburseProgressiveLoan(clientId, productId, "21 April 2026", 540.0, 2);

            GetLoansLoanIdResponse loan = getLoanDetails(loanId);
            verifyLoanStatus(loan, GetLoansLoanIdStatus::getActive);
            assertEquals(360.0, Utils.getDoubleValue(loan.getSummary().getTotalOutstanding()));

            createAndApproveReschedule(loanId, "21 April 2026", "21 May 2026", "21 June 2026");

            reAge(loanId, reAge("23 May 2026", LoanTestData.RepaymentFrequencyType.MONTHS_STRING, 1, 15));

            loan = getLoanDetails(loanId);
            assertEquals(360.0, Utils.getDoubleValue(loan.getSummary().getTotalOutstanding()));

            createAndApproveReschedule(loanId, "21 April 2026", "23 May 2026", "23 July 2026");

            loan = getLoanDetails(loanId);
            verifyLoanStatus(loan, GetLoansLoanIdStatus::getActive);

            double totalOutstanding = Utils.getDoubleValue(loan.getSummary().getTotalOutstanding());
            assertEquals(360.0, totalOutstanding, "Outstanding balance should equal principal minus downpayment");

            double totalPrincipalDue = loan.getRepaymentSchedule().getPeriods().stream()//
                    .filter(p -> p.getPeriod() != null)//
                    .mapToDouble(p -> Utils.getDoubleValue(p.getPrincipalDue()))//
                    .sum();
            assertEquals(540.0, totalPrincipalDue, "Total principal due must equal loan amount");

            List<GetLoansLoanIdRepaymentPeriod> periods = loan.getRepaymentSchedule().getPeriods();
            for (GetLoansLoanIdRepaymentPeriod period : periods) {
                if (period.getPrincipalLoanBalanceOutstanding() != null) {
                    assertTrue(Utils.getDoubleValue(period.getPrincipalLoanBalanceOutstanding()) >= 0,
                            "Balance should not be negative for period " + period.getPeriod());
                }
            }

            GetLoansLoanIdRepaymentPeriod firstUnpaid = periods.stream()//
                    .filter(p -> p.getPeriod() != null && Utils.getDoubleValue(p.getPrincipalOutstanding()) > 0)//
                    .findFirst().orElseThrow(() -> new AssertionError("Expected at least one unpaid installment"));
            assertEquals(2026, firstUnpaid.getDueDate().getYear());
            assertEquals(7, firstUnpaid.getDueDate().getMonthValue(), "First unpaid installment should be in July (shifted by 2 months)");
        });
    }

    @Test
    void testRescheduleAfterReAgeWithoutDownpayment() {
        runAt("2026-04-20", () -> {
            Long clientId = createClient("20 April 2026");
            Long productId = createLoanProduct(createProgressiveNoInterestNoDownpayment());

            Long loanId = createApproveAndDisburseProgressiveLoan(clientId, productId, "20 April 2026", 600.0, 1);

            GetLoansLoanIdResponse loan = getLoanDetails(loanId);
            verifyLoanStatus(loan, GetLoansLoanIdStatus::getActive);
            assertEquals(600.0, Utils.getDoubleValue(loan.getSummary().getTotalOutstanding()));

            createAndApproveReschedule(loanId, "20 April 2026", "20 May 2026", "18 August 2026");

            reAge(loanId, reAge("04 June 2026", LoanTestData.RepaymentFrequencyType.DAYS_STRING, 30, 20));

            loan = getLoanDetails(loanId);
            assertEquals(600.0, Utils.getDoubleValue(loan.getSummary().getTotalOutstanding()));

            createAndApproveReschedule(loanId, "20 April 2026", "04 July 2026", "02 October 2026");

            loan = getLoanDetails(loanId);
            verifyLoanStatus(loan, GetLoansLoanIdStatus::getActive);

            double totalOutstanding = Utils.getDoubleValue(loan.getSummary().getTotalOutstanding());
            assertEquals(600.0, totalOutstanding, "Outstanding balance should be 600");

            double totalPrincipalDue = loan.getRepaymentSchedule().getPeriods().stream()//
                    .filter(p -> p.getPeriod() != null)//
                    .mapToDouble(p -> Utils.getDoubleValue(p.getPrincipalDue()))//
                    .sum();
            assertEquals(600.0, totalPrincipalDue, "Total principal due must equal loan amount");

            List<GetLoansLoanIdRepaymentPeriod> periods = loan.getRepaymentSchedule().getPeriods();
            for (GetLoansLoanIdRepaymentPeriod period : periods) {
                if (period.getPrincipalLoanBalanceOutstanding() != null) {
                    assertTrue(Utils.getDoubleValue(period.getPrincipalLoanBalanceOutstanding()) >= 0,
                            "Balance should not be negative for period " + period.getPeriod());
                }
            }

            boolean hasOctoberInstallment = periods.stream()//
                    .filter(p -> p.getPeriod() != null)//
                    .anyMatch(p -> p.getDueDate().getMonthValue() == 10 && p.getDueDate().getYear() == 2026);
            assertTrue(hasOctoberInstallment, "Should have an installment shifted to October 2026");

            boolean hasJulyFourthInstallment = periods.stream()//
                    .filter(p -> p.getPeriod() != null)//
                    .anyMatch(p -> p.getDueDate().getMonthValue() == 7 && p.getDueDate().getDayOfMonth() == 4
                            && p.getDueDate().getYear() == 2026);
            assertFalse(hasJulyFourthInstallment, "Jul 4 installment should have been shifted");
        });
    }

    @Test
    void testExtraTermsAfterReAgeFollowTheReAgeFrequency() {
        runAt("2026-04-01", () -> {
            Long clientId = createClient("01 April 2026");
            Long productId = createLoanProduct(createProgressiveNoInterestMonthly(3));
            Long loanId = createApproveAndDisburseProgressiveLoan(clientId, productId, "01 April 2026", 900.0, 3);

            // WEEKLY re-age on a MONTHLY product: 4 installments due 04 May, 11 May, 18 May, 25 May 2026
            reAge(loanId, reAge("04 May 2026", LoanTestData.RepaymentFrequencyType.WEEKS_STRING, 1, 4));

            GetLoansLoanIdResponse before = getLoanDetails(loanId);
            assertEquals(900.0, Utils.getDoubleValue(before.getSummary().getTotalOutstanding()));
            final String beforeDump = describeSchedule(before);

            extendByTwoTerms(loanId, "01 April 2026", "11 May 2026");

            GetLoansLoanIdResponse after = getLoanDetails(loanId);
            final String afterDump = describeSchedule(after);
            final List<LocalDate> dues = dueDatesWithPrincipal(after);

            assertAll("extra terms after a weekly re-age",
                    () -> assertEquals(900.0, Utils.getDoubleValue(after.getSummary().getTotalOutstanding()),
                            "outstanding must not change\n" + beforeDump + afterDump),
                    () -> assertEquals(6, dues.size(), "4 re-aged + 2 extra installments\n" + beforeDump + afterDump),
                    () -> assertTrue(dues.contains(LocalDate.of(2026, 6, 1)),
                            "first extra installment must be one week after 25 May 2026 (01 Jun 2026)\n" + beforeDump + afterDump),
                    () -> assertTrue(dues.contains(LocalDate.of(2026, 6, 8)),
                            "second extra installment must be 08 Jun 2026\n" + beforeDump + afterDump));
        });
    }

    @Test
    void testExtraTermsAfterTwoReAgesUseTheLastReAge() {
        runAt("2026-04-01", () -> {
            Long clientId = createClient("01 April 2026");
            Long productId = createLoanProduct(createProgressiveNoInterestMonthly(3));
            Long loanId = createApproveAndDisburseProgressiveLoan(clientId, productId, "01 April 2026", 900.0, 3);

            // first re-age on 01 Apr: 6 monthly installments from 01 Jun 2026
            reAge(loanId, reAge("01 Jun 2026", LoanTestData.RepaymentFrequencyType.MONTHS_STRING, 1, 6));

            // second re-age on 02 Apr: 3 monthly installments from 15 Aug 2026 -> due 15 Aug, 15 Sep, 15 Oct 2026
            updateBusinessDate("2026-04-02");
            reAge(loanId, reAge("15 Aug 2026", LoanTestData.RepaymentFrequencyType.MONTHS_STRING, 1, 3));

            GetLoansLoanIdResponse before = getLoanDetails(loanId);
            assertEquals(900.0, Utils.getDoubleValue(before.getSummary().getTotalOutstanding()));
            final String beforeDump = describeSchedule(before);

            extendByTwoTerms(loanId, "02 April 2026", "15 Sep 2026");

            GetLoansLoanIdResponse after = getLoanDetails(loanId);
            final String afterDump = describeSchedule(after);
            final List<LocalDate> dues = dueDatesWithPrincipal(after);

            assertAll("extra terms after two re-ages",
                    () -> assertEquals(900.0, Utils.getDoubleValue(after.getSummary().getTotalOutstanding()),
                            "outstanding must not change\n" + beforeDump + afterDump),
                    () -> assertTrue(dues.contains(LocalDate.of(2026, 11, 15)),
                            "first extra installment must follow the last re-age (15 Nov 2026)\n" + beforeDump + afterDump),
                    () -> assertTrue(dues.contains(LocalDate.of(2026, 12, 15)),
                            "second extra installment must be 15 Dec 2026\n" + beforeDump + afterDump));
        });
    }

    @Test
    void testExtraTermsAfterRealisticReAgeKeepsASingleCoherentSchedule() {
        runAt("2026-04-01", () -> {
            Long clientId = createClient("01 April 2026");
            Long productId = createLoanProduct(createProgressiveNoInterestMonthly(3));
            // 900 over 3 monthly installments of 300: due 01 May, 01 Jun, 01 Jul 2026
            Long loanId = createApproveAndDisburseProgressiveLoan(clientId, productId, "01 April 2026", 900.0, 3);

            updateBusinessDate("2026-05-02");
            addRepaymentForLoan(loanId, 300.0, "01 May 2026");

            // 600 left, re-aged into 3 monthly installments due 01 Jul, 01 Aug, 01 Sep 2026
            reAge(loanId, reAge("01 Jul 2026", LoanTestData.RepaymentFrequencyType.MONTHS_STRING, 1, 3));

            GetLoansLoanIdResponse before = getLoanDetails(loanId);
            final String beforeDump = describeSchedule(before);
            assertEquals(600.0, Utils.getDoubleValue(before.getSummary().getTotalOutstanding()),
                    "PRECONDITION NOT MET: outstanding after re-age\n" + beforeDump);

            // expected: 2 more monthly installments after the last re-aged one: 01 Oct and 01 Nov 2026
            extendByTwoTerms(loanId, "02 May 2026", "01 Aug 2026");

            GetLoansLoanIdResponse after = getLoanDetails(loanId);
            final String afterDump = describeSchedule(after);
            final List<LocalDate> dues = dueDatesWithPrincipal(after);
            final double principalDueSum = after.getRepaymentSchedule().getPeriods().stream()//
                    .filter(p -> p.getPeriod() != null)//
                    .mapToDouble(p -> Utils.getDoubleValue(p.getPrincipalDue())).sum();

            assertAll("extra terms after a realistic re-age",
                    () -> assertEquals(600.0, Utils.getDoubleValue(after.getSummary().getTotalOutstanding()),
                            "outstanding must not change\n" + beforeDump + afterDump),
                    () -> assertEquals(900.0, principalDueSum,
                            "sum of principal due over the schedule must equal the loan amount\n" + beforeDump + afterDump),
                    () -> assertEquals(dues.stream().distinct().count(), dues.size(), "no duplicate due dates\n" + beforeDump + afterDump),
                    () -> assertFalse(dues.contains(LocalDate.of(2026, 6, 1)),
                            "the original 01 Jun installment was replaced by the re-age and must not come back\n" + beforeDump + afterDump),
                    () -> assertTrue(dues.contains(LocalDate.of(2026, 10, 1)),
                            "first extra installment must be 01 Oct 2026\n" + beforeDump + afterDump),
                    () -> assertTrue(dues.contains(LocalDate.of(2026, 11, 1)),
                            "second extra installment must be 01 Nov 2026\n" + beforeDump + afterDump));
        });
    }

    private PostLoanProductsRequest createProgressiveNoInterestWithDownpayment() {
        return customizeProduct(fourInstallmentsProgressiveWithAdvancedAllocation(), p -> p//
                .numberOfRepayments(2)//
                .interestRatePerPeriod(0.0)//
                .repaymentEvery(1)//
                .repaymentFrequencyType(LoanTestData.RepaymentFrequencyType.MONTHS_L)//
                .enableDownPayment(true)//
                .disbursedAmountPercentageForDownPayment(BigDecimal.valueOf(33.333333))//
                .enableAutoRepaymentForDownPayment(true)//
                .currencyCode("GBP"));
    }

    private PostLoanProductsRequest createProgressiveNoInterestNoDownpayment() {
        return customizeProduct(fourInstallmentsProgressiveWithAdvancedAllocation(), p -> p//
                .numberOfRepayments(1)//
                .interestRatePerPeriod(0.0)//
                .repaymentEvery(30)//
                .repaymentFrequencyType(LoanTestData.RepaymentFrequencyType.DAYS_L)//
                .enableDownPayment(false));
    }

    private PostLoanProductsRequest createProgressiveNoInterestMonthly(final int numberOfRepayments) {
        return customizeProduct(fourInstallmentsProgressiveWithAdvancedAllocation(), p -> p//
                .numberOfRepayments(numberOfRepayments)//
                .interestRatePerPeriod(0.0)//
                .repaymentEvery(1)//
                .repaymentFrequencyType(LoanTestData.RepaymentFrequencyType.MONTHS_L)//
                .enableDownPayment(false)//
                .currencyCode("GBP"));
    }

    /** Due dates of the periods that still carry principal, in schedule order. */
    private List<LocalDate> dueDatesWithPrincipal(final GetLoansLoanIdResponse loan) {
        return loan.getRepaymentSchedule().getPeriods().stream()//
                .filter(p -> p.getPeriod() != null)//
                .filter(p -> Utils.getDoubleValue(p.getPrincipalDue()) > 0)//
                .map(GetLoansLoanIdRepaymentPeriod::getDueDate)//
                .collect(Collectors.toList());
    }

    private String describeSchedule(final GetLoansLoanIdResponse loan) {
        final StringBuilder sb = new StringBuilder("Schedule:\n");
        loan.getRepaymentSchedule().getPeriods().forEach(p -> sb.append(String.format("  nr=%s from=%s due=%s principalDue=%s%n",
                p.getPeriod(), p.getFromDate(), p.getDueDate(), p.getPrincipalDue())));
        return sb.toString();
    }

    private void extendByTwoTerms(final Long loanId, final String submittedOn, final String rescheduleFrom) {
        loanHelper.createAndApproveRescheduleRequest(LoanRequestBuilders.rescheduleWithExtraTerms(loanId, submittedOn, rescheduleFrom, 2),
                LoanRequestBuilders.approveReschedule(submittedOn));
    }

}
