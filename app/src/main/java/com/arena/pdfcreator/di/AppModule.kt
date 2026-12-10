package com.arena.pdfcreator.di

import android.content.Context
import androidx.room.Room
import com.arena.pdfcreator.database.DocumentDao
import com.arena.pdfcreator.database.FavoriteDao
import com.arena.pdfcreator.database.HistoryDao
import com.arena.pdfcreator.database.PdfCreatorDatabase
import com.arena.pdfcreator.datastore.SettingsRepository
import com.arena.pdfcreator.domain.DocumentRepository
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.BookmarkEngine
import com.arena.pdfcreator.pdf.CompressEngine
import com.arena.pdfcreator.pdf.FormEngine
import com.arena.pdfcreator.pdf.OverlayEngine
import com.arena.pdfcreator.pdf.EditEngine
import com.arena.pdfcreator.pdf.ExtractEngine
import com.arena.pdfcreator.pdf.ImageToPdfEngine
import com.arena.pdfcreator.pdf.MergePdfEngine
import com.arena.pdfcreator.pdf.PageManagerEngine
import com.arena.pdfcreator.pdf.PageOpsEngine
import com.arena.pdfcreator.pdf.PdfInspector
import com.arena.pdfcreator.pdf.PdfToImagesEngine
import com.arena.pdfcreator.pdf.SecurityEngine
import com.arena.pdfcreator.pdf.SplitPdfEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PdfCreatorDatabase =
        Room.databaseBuilder(context, PdfCreatorDatabase::class.java, "pdf_creator.db")
            .fallbackToDestructiveMigration()
            .build()

    @Provides fun provideDocumentDao(db: PdfCreatorDatabase): DocumentDao = db.documentDao()
    @Provides fun provideHistoryDao(db: PdfCreatorDatabase): HistoryDao = db.historyDao()
    @Provides fun provideFavoriteDao(db: PdfCreatorDatabase): FavoriteDao = db.favoriteDao()

    @Provides
    @Singleton
    fun provideFileStore(@ApplicationContext context: Context): FileStore = FileStore(context)

    @Provides
    @Singleton
    fun provideSettings(@ApplicationContext context: Context): SettingsRepository = SettingsRepository(context)

    @Provides
    @Singleton
    fun provideDocumentRepository(
        @ApplicationContext context: Context,
        documentDao: DocumentDao,
        historyDao: HistoryDao,
        favoriteDao: FavoriteDao,
        fileStore: FileStore
    ): DocumentRepository = DocumentRepository(context, documentDao, historyDao, favoriteDao, fileStore)

    @Provides @Singleton fun provideImageToPdfEngine(): ImageToPdfEngine = ImageToPdfEngine()
    @Provides @Singleton fun provideMergeEngine(): MergePdfEngine = MergePdfEngine()
    @Provides @Singleton fun provideSplitEngine(): SplitPdfEngine = SplitPdfEngine()
    @Provides @Singleton fun providePageOpsEngine(): PageOpsEngine = PageOpsEngine()
    @Provides @Singleton fun providePageManagerEngine(): PageManagerEngine = PageManagerEngine()
    @Provides @Singleton fun provideCompressEngine(): CompressEngine = CompressEngine()
    @Provides @Singleton fun providePdfToImagesEngine(): PdfToImagesEngine = PdfToImagesEngine()
    @Provides @Singleton fun provideEditEngine(): EditEngine = EditEngine()
    @Provides @Singleton fun provideSecurityEngine(): SecurityEngine = SecurityEngine()
    @Provides @Singleton fun provideExtractEngine(): ExtractEngine = ExtractEngine()
    @Provides @Singleton fun provideInspector(): PdfInspector = PdfInspector()
    @Provides @Singleton fun provideBookmarkEngine(): BookmarkEngine = BookmarkEngine()
    @Provides @Singleton fun provideOverlayEngine(): OverlayEngine = OverlayEngine()
    @Provides @Singleton fun provideFormEngine(): FormEngine = FormEngine()
}
