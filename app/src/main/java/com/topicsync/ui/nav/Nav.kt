package com.topicsync.ui.nav

import androidx.compose.runtime.*
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.topicsync.core.model.Profile
import com.topicsync.di.ServiceLocator
import com.topicsync.feature.onboarding.OnboardingScreen
import com.topicsync.feature.profile.ProfileScreen
import com.topicsync.feature.question.QuestionScreen
import com.topicsync.feature.topicdetail.TopicDetailScreen
import com.topicsync.feature.topics.TopicsScreen
import com.topicsync.ui.components.CenterMessage

object Routes {
    const val ONBOARDING = "onboarding"
    const val TOPICS = "topics"
    const val PROFILE = "profile"
    fun topic(id: String) = "topic/$id"
    fun question(t: String, q: String) = "question/$t/$q"
}

private sealed interface Load { object Loading : Load; object None : Load; data class Has(val p: Profile) : Load }

@Composable
fun AppRoot() {
    val load by produceState<Load>(Load.Loading) {
        ServiceLocator.profiles.profile.collect { value = if (it == null) Load.None else Load.Has(it) }
    }
    when (val l = load) {
        Load.Loading -> CenterMessage("…")
        else -> {
            val nav = rememberNavController()
            val start = if (l is Load.Has) Routes.TOPICS else Routes.ONBOARDING
            NavHost(nav, startDestination = start) {
                composable(Routes.ONBOARDING) {
                    OnboardingScreen(onDone = { nav.navigate(Routes.TOPICS) { popUpTo(Routes.ONBOARDING) { inclusive = true } } })
                }
                composable(Routes.TOPICS) {
                    TopicsScreen(
                        onOpen = { id -> nav.navigate(Routes.topic(id)) },
                        onProfile = { nav.navigate(Routes.PROFILE) }
                    )
                }
                composable(Routes.PROFILE) { ProfileScreen(onBack = { nav.popBackStack() }) }
                composable("topic/{id}") { e ->
                    val id = e.arguments?.getString("id") ?: return@composable
                    TopicDetailScreen(
                        topicId = id,
                        onBack = { nav.popBackStack() },
                        onOpenQuestion = { qid -> nav.navigate(Routes.question(id, qid)) }
                    )
                }
                composable("question/{tid}/{qid}") { e ->
                    val tid = e.arguments?.getString("tid") ?: return@composable
                    val qid = e.arguments?.getString("qid") ?: return@composable
                    QuestionScreen(topicId = tid, questionId = qid, onBack = { nav.popBackStack() })
                }
            }
        }
    }
}
