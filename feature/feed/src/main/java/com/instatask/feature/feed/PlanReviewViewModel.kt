package com.instatask.feature.feed

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.PlanEntity
import com.instatask.core.worker.FeedOrdering
import com.instatask.core.worker.PlanActionResult
import com.instatask.core.worker.PlanRepository
import com.instatask.core.worker.StepEdit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Operations for the Plan Review UI. */
@HiltViewModel
class PlanReviewViewModel @Inject constructor(
    app: Application,
    private val dao: InstaTaskDao,
    private val repository: PlanRepository,
) : AndroidViewModel(app) {
    private val _lastResult = MutableStateFlow<PlanActionResult?>(null)
    val lastResult = _lastResult.asStateFlow()

    fun observePlan(planId: String): Flow<PlanEntity?> = dao.observePlanById(planId)

    fun saveEdits(planId: String, goalTitle: String, steps: List<StepEdit>) =
        perform { repository.saveEdits(planId, goalTitle, steps) }

    fun saveAndApprove(planId: String, goalTitle: String, steps: List<StepEdit>) =
        perform { repository.saveAndApprove(planId, goalTitle, steps) }

    fun approve(planId: String) = perform { repository.approve(planId) }

    fun discard(planId: String) = perform { repository.discard(planId) }

    fun consumeResult() {
        _lastResult.value = null
    }

    private fun perform(action: suspend () -> PlanActionResult) {
        viewModelScope.launch {
            val result = action()
            _lastResult.value = result
            if (result == PlanActionResult.SUCCESS) {
                FeedOrdering.enqueueBatch(WorkManager.getInstance(getApplication()))
            }
        }
    }
}
