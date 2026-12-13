package com.opendroid.ai.core.agent

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.opendroid.ai.core.memory.WorkingMemory
import com.opendroid.ai.data.db.dao.PlanDao
import com.opendroid.ai.data.db.entities.PlanEntity
import com.opendroid.ai.data.models.Plan
import com.opendroid.ai.data.models.PlanStatus
import com.opendroid.ai.data.models.PlanStep
import com.opendroid.ai.data.models.StepStatus
import com.opendroid.ai.data.repository.PlanRepository
import dagger.Lazy
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A run that ends any way at all leaves no RUNNING plan behind, and Stop needs no fingerprint. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = PlanManagerRewriteStepsTestApplication::class)
class RunStateResetTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val repository = PlanRepository(FakeDao())

    private fun plan(status: PlanStatus, stepStatus: StepStatus) = Plan(
        planId = "p1", goal = "g", estimatedDuration = "", estimatedSteps = 2,
        steps = listOf(
            PlanStep(stepId = "s1", order = 1, description = "a", action = "OPEN_APP", status = StepStatus.COMPLETED),
            PlanStep(stepId = "s2", order = 2, description = "b", action = "WAIT", status = stepStatus)
        ),
        status = status
    )

    private fun manager() = PlanManager(
        planRepository = repository,
        workingMemory = WorkingMemory(context, DeviceStateProvider(context)),
        planValidator = Lazy { error("Not used by these tests") }
    )

    @Test fun `stopPlan marks a running plan STOPPED and its running step failed with the note`() = runBlocking {
        repository.savePlan(plan(PlanStatus.RUNNING, StepStatus.RUNNING))
        val m = manager().also { it.loadPlan("p1") }
        m.stopPlan("p1", "Stopped: test note")
        val stored = repository.getPlanById("p1")!!
        assertEquals(PlanStatus.STOPPED, stored.status)
        assertEquals(StepStatus.FAILED, stored.steps[1].status)
        assertEquals("Stopped: test note", stored.steps[1].error)
        assertEquals(StepStatus.COMPLETED, stored.steps[0].status)
        // A stopped plan cannot be moved back to RUNNING.
        m.updatePlanStatus(PlanStatus.RUNNING)
        assertEquals(PlanStatus.STOPPED, m.currentPlan.value?.status)
        assertNull(m.getActiveStep())
    }

    @Test fun `stopPlan does nothing to a finished plan or to another plan`() = runBlocking {
        repository.savePlan(plan(PlanStatus.COMPLETED, StepStatus.COMPLETED))
        val m = manager().also { it.loadPlan("p1") }
        m.stopPlan("p1")
        assertEquals(PlanStatus.COMPLETED, m.currentPlan.value?.status)
        repository.savePlan(plan(PlanStatus.RUNNING, StepStatus.RUNNING))
        val m2 = manager().also { it.loadPlan("p1") }
        m2.stopPlan("other")
        assertEquals(PlanStatus.RUNNING, m2.currentPlan.value?.status)
    }

    @Test fun `a plan left RUNNING at app start becomes STOPPED with a note, others are untouched`() = runBlocking {
        repository.savePlan(plan(PlanStatus.RUNNING, StepStatus.RUNNING))
        repository.savePlan(plan(PlanStatus.COMPLETED, StepStatus.COMPLETED).copy(planId = "p2"))
        repository.savePlan(plan(PlanStatus.PROPOSED, StepStatus.PENDING).copy(planId = "p3"))
        assertEquals(1, repository.stopStaleRunningPlans())
        val p1 = repository.getPlanById("p1")!!
        assertEquals(PlanStatus.STOPPED, p1.status)
        assertTrue(p1.steps[1].error!!.startsWith("Stopped:"))
        assertEquals(PlanStatus.COMPLETED, repository.getPlanById("p2")!!.status)
        assertEquals(PlanStatus.PROPOSED, repository.getPlanById("p3")!!.status)
        assertEquals(0, repository.stopStaleRunningPlans())
    }

    // ---- wiring, pinned in source (AgentLoop is not built by tests) ----

    private val main = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
        .let { File(it, "src/main/java/com/opendroid/ai") }
    private val loop get() = File(main, "core/agent/AgentLoop.kt").readText()

    @Test fun `every run ends through resetAfterRun, even when cancelled`() {
        val l = loop
        val wrapper = l.substring(l.indexOf("private suspend fun executePlanLoop("), l.indexOf("private suspend fun resetAfterRun("))
        assertTrue(wrapper.contains("runPlanLoop("))
        assertTrue(wrapper.contains("withContext(NonCancellable) { resetAfterRun(plan.planId) }"))
        val reset = l.substring(l.indexOf("private suspend fun resetAfterRun("), l.indexOf("private suspend fun returnToApproval("))
        assertTrue(reset.contains("planManager.stopPlan("))
        assertTrue(reset.contains("approvals.clear()"))
        assertTrue(reset.contains("AgentState.Idle"))
    }

    @Test fun `a guard stop marks the plan STOPPED`() {
        val l = loop
        val decl = l.substring(l.indexOf("private suspend fun cancelDeclinedPlan("), l.indexOf("private suspend fun requireGate(") )
        assertTrue(decl.contains("planManager.stopPlan("))
    }

    @Test fun `the app start stops stale running plans`() {
        assertTrue(File(main, "OpenDroidApp.kt").readText().contains("planRepository.stopStaleRunningPlans()"))
    }

    @Test fun `Stop needs no fingerprint and is never gated`() {
        val l = loop
        val stop = l.substring(l.indexOf("override fun cancelCurrentTask()"), l.indexOf("private suspend fun resolveStaleProposedPlan("))
        assertFalse(stop.contains("requireGate("))
        assertFalse(stop.contains("biometricGate"))
        assertTrue(stop.contains("actionGuard.stop()"))
        // Stop still ends a plan when no job is running.
        assertTrue(stop.contains("jobToCancel?.cancel()"))
    }

    private class FakeDao : PlanDao {
        private val plans = linkedMapOf<String, PlanEntity>()
        override fun getAllPlansFlow(): Flow<List<PlanEntity>> = emptyFlow()
        override suspend fun getAllPlans(): List<PlanEntity> = plans.values.toList()
        override suspend fun getPlanById(planId: String): PlanEntity? = plans[planId]
        override suspend fun insertOrUpdatePlan(plan: PlanEntity) { plans[plan.planId] = plan }
        override suspend fun deletePlan(planId: String) { plans.remove(planId) }
    }
}
