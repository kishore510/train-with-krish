package dev.krishnabuilds.fitness.data.repo

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.krishnabuilds.fitness.domain.guides.Guide
import dev.krishnabuilds.fitness.domain.guides.GuideParser
import javax.inject.Inject
import javax.inject.Singleton

/** The health guides bundled in assets/guides, read once. */
@Singleton
class GuideRepository @Inject constructor(@ApplicationContext private val context: Context) {
    val all: List<Guide> by lazy {
        val names = context.assets.list(DIR).orEmpty().filter { it.endsWith(".md") }.sorted()
        names.mapNotNull { name ->
            runCatching { context.assets.open("$DIR/$name").bufferedReader().use { GuideParser.parse(it.readText()) } }
                .onFailure { Log.w("Guides", "Skipping $name: ${it.message}") }
                .getOrNull()
        }
    }

    private val byId: Map<String, Guide> by lazy { all.associateBy { it.id } }

    fun get(id: String): Guide? = byId[id]

    companion object {
        const val DIR = "guides"
    }
}
