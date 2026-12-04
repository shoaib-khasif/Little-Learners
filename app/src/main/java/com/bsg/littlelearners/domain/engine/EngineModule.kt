package com.bsg.littlelearners.domain.engine

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Provides the stateless learning-engine components so tests can substitute seeded versions. */
@Module
@InstallIn(SingletonComponent::class)
object EngineModule {
    @Provides fun provideQuestionGenerator(): QuestionGenerator = QuestionGenerator()
    @Provides fun provideAnswerEvaluator(): AnswerEvaluator = AnswerEvaluator(PronunciationScorer.Unavailable)
    @Provides fun provideFeedbackProvider(): FeedbackProvider = FeedbackProvider()
}
