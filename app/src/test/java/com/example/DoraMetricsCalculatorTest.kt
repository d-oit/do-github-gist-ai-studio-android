package com.example

import com.example.core.util.DoraMetricsCalculator
import com.example.core.util.DoraMetricsCalculator.DoraTier
import com.example.core.util.DoraMetricsCalculator.WorkflowRunConclusion
import com.example.core.util.DoraMetricsCalculator.WorkflowRunSample
import org.junit.Assert.assertEquals
import org.junit.Test

class DoraMetricsCalculatorTest {

  @Test
  fun calculateEmptyInputsReturnsLowDeploymentAndNoDataForOtherMetrics() {
    val snapshot =
      DoraMetricsCalculator.calculate(
        releaseTimestampsSeconds = emptyList(),
        commitTimestampsSeconds = emptyList(),
        releaseTimestampForLeadTimeSeconds = 1_700_000_000L,
        workflowRuns = emptyList(),
      )

    assertEquals(0, snapshot.releasesLast30Days)
    assertEquals(0.0, snapshot.deploymentsPerWeek, 0.001)
    assertEquals(DoraTier.LOW, snapshot.deploymentFrequencyTier)
    assertEquals(DoraTier.NO_DATA, snapshot.leadTimeTier)
    assertEquals(DoraTier.NO_DATA, snapshot.changeFailureRateTier)
    assertEquals(DoraTier.NO_DATA, snapshot.timeToRestoreTier)
  }

  @Test
  fun calculateEliteSnapshotClassifiesAllFourMetricsAsElite() {
    val releaseTime = 1_700_000_000L
    val thirtyDailyReleases = (0 until 30).map { releaseTime - (it * 86_400L) }
    val commits = listOf(releaseTime - 3_600L, releaseTime - 7_200L, releaseTime - 10_800L)
    val runs = buildList {
      add(
        WorkflowRunSample(
          releaseTime - 10_000L,
          releaseTime - 9_600L,
          WorkflowRunConclusion.FAILURE,
        ),
      )
      add(
        WorkflowRunSample(
          releaseTime - 9_000L,
          releaseTime - 7_800L,
          WorkflowRunConclusion.SUCCESS,
        ),
      )
      repeat(18) { idx ->
        val t = releaseTime - ((idx + 1) * 20_000L)
        add(WorkflowRunSample(t, t + 300L, WorkflowRunConclusion.SUCCESS))
      }
    }

    val snapshot =
      DoraMetricsCalculator.calculate(
        releaseTimestampsSeconds = thirtyDailyReleases,
        commitTimestampsSeconds = commits,
        releaseTimestampForLeadTimeSeconds = releaseTime,
        workflowRuns = runs,
      )

    assertEquals(30, snapshot.releasesLast30Days)
    assertEquals(DoraTier.ELITE, snapshot.deploymentFrequencyTier)
    assertEquals(2.0, snapshot.medianLeadTimeHours, 0.01)
    assertEquals(2.0, snapshot.meanLeadTimeHours, 0.01)
    assertEquals(DoraTier.ELITE, snapshot.leadTimeTier)
    assertEquals(20, snapshot.totalReleaseRuns)
    assertEquals(1, snapshot.failedReleaseRuns)
    assertEquals(5.0, snapshot.changeFailureRatePercent, 0.01)
    assertEquals(DoraTier.ELITE, snapshot.changeFailureRateTier)
    assertEquals(1, snapshot.recoveryCount)
    assertEquals(0.5, snapshot.meanTimeToRestoreHours, 0.01)
    assertEquals(DoraTier.ELITE, snapshot.timeToRestoreTier)
  }

  @Test
  fun calculateMediumAndHighTiersIgnoreCancelledRunsAndPairConsecutiveFailures() {
    val releaseTime = 1_700_000_000L
    val fiveReleases = (0 until 5).map { releaseTime - (it * 5 * 86_400L) }
    // Even count of commits tests median averaging: (48h + 96h) / 2 = 72h -> HIGH
    val commits = listOf(releaseTime - 48L * 3_600L, releaseTime - 96L * 3_600L)
    val runs =
      listOf(
        // Cancelled run must be ignored completely
        WorkflowRunSample(1_000L, 1_100L, WorkflowRunConclusion.CANCELLED),
        // Two consecutive failures should start MTTR timer at first failure (1_200L) and recover at
        // 87_600L (24h)
        WorkflowRunSample(1_200L, 1_200L, WorkflowRunConclusion.FAILURE),
        WorkflowRunSample(2_000L, 2_000L, WorkflowRunConclusion.FAILURE),
        WorkflowRunSample(3_000L, 87_600L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(4_000L, 4_100L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(5_000L, 5_100L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(6_000L, 6_100L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(7_000L, 7_100L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(8_000L, 8_100L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(9_000L, 9_100L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(10_000L, 10_100L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(11_000L, 11_100L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(12_000L, 12_100L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(13_000L, 13_100L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(14_000L, 14_100L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(15_000L, 15_100L, WorkflowRunConclusion.SUCCESS),
      )

    val snapshot =
      DoraMetricsCalculator.calculate(
        releaseTimestampsSeconds = fiveReleases,
        commitTimestampsSeconds = commits,
        releaseTimestampForLeadTimeSeconds = releaseTime,
        workflowRuns = runs,
      )

    assertEquals(DoraTier.HIGH, snapshot.deploymentFrequencyTier)
    assertEquals(72.0, snapshot.medianLeadTimeHours, 0.01)
    assertEquals(DoraTier.HIGH, snapshot.leadTimeTier)
    assertEquals(15, snapshot.totalReleaseRuns)
    assertEquals(2, snapshot.failedReleaseRuns)
    assertEquals(13.33, snapshot.changeFailureRatePercent, 0.01)
    assertEquals(DoraTier.MEDIUM, snapshot.changeFailureRateTier)
    assertEquals(1, snapshot.recoveryCount)
    assertEquals(24.0, snapshot.meanTimeToRestoreHours, 0.01)
    assertEquals(DoraTier.HIGH, snapshot.timeToRestoreTier)
  }

  @Test
  fun calculateSlowLeadTimeAndHighFailureRateClassifiesLow() {
    val releaseTime = 1_700_000_000L
    val singleRelease = listOf(releaseTime)
    val oldCommits = listOf(releaseTime - (900L * 3_600L))
    val runs =
      listOf(
        WorkflowRunSample(1_000L, 1_000L, WorkflowRunConclusion.FAILURE),
        WorkflowRunSample(2_000L, 720_000L, WorkflowRunConclusion.SUCCESS),
        WorkflowRunSample(721_000L, 721_100L, WorkflowRunConclusion.FAILURE),
      )

    val snapshot =
      DoraMetricsCalculator.calculate(
        releaseTimestampsSeconds = singleRelease,
        commitTimestampsSeconds = oldCommits,
        releaseTimestampForLeadTimeSeconds = releaseTime,
        workflowRuns = runs,
      )

    assertEquals(DoraTier.MEDIUM, snapshot.deploymentFrequencyTier)
    assertEquals(DoraTier.LOW, snapshot.leadTimeTier)
    assertEquals(DoraTier.LOW, snapshot.changeFailureRateTier)
    assertEquals(DoraTier.LOW, snapshot.timeToRestoreTier)
  }
}
