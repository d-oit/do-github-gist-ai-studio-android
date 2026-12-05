package com.example.core.util

/**
 * Computes and classifies the four DORA (DevOps Research and Assessment) delivery metrics:
 * Deployment Frequency, Lead Time for Changes, Change Failure Rate, and Time to Restore Service.
 */
object DoraMetricsCalculator {
  const val WINDOW_DAYS_30 = 30
  private const val HOURS_PER_DAY = 24.0
  private const val DAYS_PER_WEEK = 7.0
  private const val WEEKS_IN_30_DAYS = WINDOW_DAYS_30 / DAYS_PER_WEEK
  private const val HOURS_IN_WEEK = 168.0
  private const val HOURS_IN_MONTH = 720.0
  private const val PERCENT_SCALE = 100.0
  private const val ROUND_FACTOR = 100.0

  private const val ELITE_DEPLOY_PER_DAY = 1.0
  private const val HIGH_DEPLOY_PER_WEEK = 1.0
  private const val MEDIUM_DEPLOY_PER_MONTH = 1.0

  private const val ELITE_LEAD_TIME_HOURS = 24.0
  private const val HIGH_LEAD_TIME_HOURS = HOURS_IN_WEEK
  private const val MEDIUM_LEAD_TIME_HOURS = HOURS_IN_MONTH

  private const val ELITE_CFR_PERCENT = 5.0
  private const val HIGH_CFR_PERCENT = 10.0
  private const val MEDIUM_CFR_PERCENT = 15.0

  private const val ELITE_MTTR_HOURS = 1.0
  private const val HIGH_MTTR_HOURS = HOURS_PER_DAY
  private const val MEDIUM_MTTR_HOURS = HOURS_IN_WEEK

  enum class DoraTier {
    ELITE,
    HIGH,
    MEDIUM,
    LOW,
    NO_DATA,
  }

  enum class WorkflowRunConclusion {
    SUCCESS,
    FAILURE,
    CANCELLED,
  }

  data class WorkflowRunSample(
    val createdAtSeconds: Long,
    val updatedAtSeconds: Long,
    val conclusion: WorkflowRunConclusion,
  )

  data class DoraSnapshot(
    val releasesLast30Days: Int,
    val deploymentsPerWeek: Double,
    val deploymentFrequencyTier: DoraTier,
    val medianLeadTimeHours: Double,
    val meanLeadTimeHours: Double,
    val leadTimeTier: DoraTier,
    val totalReleaseRuns: Int,
    val failedReleaseRuns: Int,
    val changeFailureRatePercent: Double,
    val changeFailureRateTier: DoraTier,
    val recoveryCount: Int,
    val meanTimeToRestoreHours: Double,
    val timeToRestoreTier: DoraTier,
  )

  fun calculate(
    releaseTimestampsSeconds: List<Long>,
    commitTimestampsSeconds: List<Long>,
    releaseTimestampForLeadTimeSeconds: Long,
    workflowRuns: List<WorkflowRunSample>,
  ): DoraSnapshot {
    val releases30d = releaseTimestampsSeconds.size
    val deploymentsPerDay = releases30d / WINDOW_DAYS_30.toDouble()
    val deploymentsPerWeek = round2(releases30d / WEEKS_IN_30_DAYS)
    val deployTier = classifyDeploymentFrequency(releases30d, deploymentsPerDay, deploymentsPerWeek)

    val leadTimesHours =
      commitTimestampsSeconds
        .filter { it in 1..releaseTimestampForLeadTimeSeconds }
        .map { (releaseTimestampForLeadTimeSeconds - it) / 3600.0 }
        .sorted()

    val medianLeadHours =
      if (leadTimesHours.isEmpty()) 0.0
      else {
        val mid = leadTimesHours.size / 2
        if (leadTimesHours.size % 2 == 1) round2(leadTimesHours[mid])
        else round2((leadTimesHours[mid - 1] + leadTimesHours[mid]) / 2.0)
      }
    val meanLeadHours =
      if (leadTimesHours.isEmpty()) 0.0 else round2(leadTimesHours.sum() / leadTimesHours.size)
    val leadTier =
      if (leadTimesHours.isEmpty()) DoraTier.NO_DATA else classifyLeadTime(medianLeadHours)

    val completedRuns =
      workflowRuns
        .filter { it.conclusion != WorkflowRunConclusion.CANCELLED }
        .sortedBy { it.createdAtSeconds }
    val totalRuns = completedRuns.size
    val failedRuns = completedRuns.count { it.conclusion == WorkflowRunConclusion.FAILURE }
    val cfrPercent =
      if (totalRuns == 0) 0.0 else round2((failedRuns.toDouble() / totalRuns) * PERCENT_SCALE)
    val cfrTier = if (totalRuns == 0) DoraTier.NO_DATA else classifyChangeFailureRate(cfrPercent)

    val recoveryDurationsHours = mutableListOf<Double>()
    var activeFailureStartSeconds: Long? = null
    for (run in completedRuns) {
      when (run.conclusion) {
        WorkflowRunConclusion.FAILURE -> {
          if (activeFailureStartSeconds == null) {
            activeFailureStartSeconds = run.updatedAtSeconds
          }
        }
        WorkflowRunConclusion.SUCCESS -> {
          val failureStart = activeFailureStartSeconds
          if (failureStart != null && run.updatedAtSeconds >= failureStart) {
            recoveryDurationsHours.add((run.updatedAtSeconds - failureStart) / 3600.0)
            activeFailureStartSeconds = null
          }
        }
        WorkflowRunConclusion.CANCELLED -> Unit
      }
    }

    val mttrHours =
      if (recoveryDurationsHours.isEmpty()) 0.0
      else round2(recoveryDurationsHours.sum() / recoveryDurationsHours.size)
    val mttrTier =
      if (recoveryDurationsHours.isEmpty()) DoraTier.NO_DATA else classifyMttr(mttrHours)

    return DoraSnapshot(
      releasesLast30Days = releases30d,
      deploymentsPerWeek = deploymentsPerWeek,
      deploymentFrequencyTier = deployTier,
      medianLeadTimeHours = medianLeadHours,
      meanLeadTimeHours = meanLeadHours,
      leadTimeTier = leadTier,
      totalReleaseRuns = totalRuns,
      failedReleaseRuns = failedRuns,
      changeFailureRatePercent = cfrPercent,
      changeFailureRateTier = cfrTier,
      recoveryCount = recoveryDurationsHours.size,
      meanTimeToRestoreHours = mttrHours,
      timeToRestoreTier = mttrTier,
    )
  }

  private fun classifyDeploymentFrequency(
    releases30d: Int,
    deploymentsPerDay: Double,
    deploymentsPerWeek: Double,
  ): DoraTier =
    when {
      releases30d == 0 -> DoraTier.LOW
      deploymentsPerDay >= ELITE_DEPLOY_PER_DAY -> DoraTier.ELITE
      deploymentsPerWeek >= HIGH_DEPLOY_PER_WEEK -> DoraTier.HIGH
      releases30d >= MEDIUM_DEPLOY_PER_MONTH -> DoraTier.MEDIUM
      else -> DoraTier.LOW
    }

  private fun classifyLeadTime(medianHours: Double): DoraTier =
    when {
      medianHours <= ELITE_LEAD_TIME_HOURS -> DoraTier.ELITE
      medianHours <= HIGH_LEAD_TIME_HOURS -> DoraTier.HIGH
      medianHours <= MEDIUM_LEAD_TIME_HOURS -> DoraTier.MEDIUM
      else -> DoraTier.LOW
    }

  private fun classifyChangeFailureRate(cfrPercent: Double): DoraTier =
    when {
      cfrPercent <= ELITE_CFR_PERCENT -> DoraTier.ELITE
      cfrPercent <= HIGH_CFR_PERCENT -> DoraTier.HIGH
      cfrPercent <= MEDIUM_CFR_PERCENT -> DoraTier.MEDIUM
      else -> DoraTier.LOW
    }

  private fun classifyMttr(mttrHours: Double): DoraTier =
    when {
      mttrHours <= ELITE_MTTR_HOURS -> DoraTier.ELITE
      mttrHours <= HIGH_MTTR_HOURS -> DoraTier.HIGH
      mttrHours <= MEDIUM_MTTR_HOURS -> DoraTier.MEDIUM
      else -> DoraTier.LOW
    }

  private fun round2(value: Double): Double = kotlin.math.round(value * ROUND_FACTOR) / ROUND_FACTOR
}
