package com.arena.pdfcreator.ui.tools

import androidx.compose.runtime.Composable

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.arena.pdfcreator.ui.AppViewModel
import com.arena.pdfcreator.ui.i18n.AppStrings
import com.arena.pdfcreator.ui.navigation.Routes
import com.arena.pdfcreator.ui.tools.create.ImagesToPdfScreen
import com.arena.pdfcreator.ui.tools.create.ImagesToPdfSuccessScreen
import com.arena.pdfcreator.ui.tools.create.TextToPdfScreen
import com.arena.pdfcreator.ui.tools.edit.EditPdfScreen
import com.arena.pdfcreator.ui.tools.edit.EditWorkspaceScreen
import com.arena.pdfcreator.ui.tools.edit.PageNumbersScreen
import com.arena.pdfcreator.ui.tools.edit.RedactScreen
import com.arena.pdfcreator.ui.tools.edit.SignPdfScreen
import com.arena.pdfcreator.ui.tools.edit.WatermarkScreen
import com.arena.pdfcreator.ui.tools.organize.MergePdfScreen
import com.arena.pdfcreator.ui.tools.organize.OrganizePagesScreen
import com.arena.pdfcreator.ui.tools.organize.RotatePagesScreen
import com.arena.pdfcreator.ui.tools.organize.SplitPdfScreen
import com.arena.pdfcreator.ui.tools.optimize.CompressPdfScreen
import com.arena.pdfcreator.ui.tools.optimize.OptimizePdfScreen
import com.arena.pdfcreator.ui.tools.convert.PdfToImagesScreen
import com.arena.pdfcreator.ui.tools.convert.PdfToTextScreen
import com.arena.pdfcreator.ui.tools.convert.ExtractImagesScreen
import com.arena.pdfcreator.ui.tools.security.MetadataScreen
import com.arena.pdfcreator.ui.tools.security.ProtectPdfScreen
import com.arena.pdfcreator.ui.tools.security.UnlockPdfScreen
import com.arena.pdfcreator.ui.tools.advanced.PdfInfoScreen
import com.arena.pdfcreator.ui.tools.advanced.GenericToolScreen

fun NavGraphBuilder.toolGraph(
    navController: NavHostController,
    appViewModel: AppViewModel,
    strings: AppStrings,
    bottomBar: @Composable () -> Unit
) {
    val home: () -> Unit = { navController.navigate(Routes.DASHBOARD) { launchSingleTop = true } }
    val back: () -> Unit = { navController.popBackStack() }

    composable(Routes.ImagesToPdf) {
        ImagesToPdfScreen(strings, back, home, bottomBar) { docId ->
            navController.navigate(Routes.imagesToPdfSuccess(docId))
        }
    }
    composable(
        Routes.ImagesToPdfSuccess,
        arguments = listOf(navArgument("docId") { type = NavType.LongType })
    ) { entry ->
        ImagesToPdfSuccessScreen(
            documentId = entry.arguments?.getLong("docId") ?: 0L,
            strings = strings,
            onBack = back,
            onHome = home,
            onCreateAnother = { navController.popBackStack() }
        )
    }
    composable(Routes.TextToPdf) { TextToPdfScreen(strings, back, home, bottomBar) }

    composable(Routes.MergePdf) { MergePdfScreen(strings, back, home, bottomBar) }
    composable(Routes.SplitPdf) { SplitPdfScreen(strings, back, home, bottomBar) }
    composable(Routes.CompressPdf) { CompressPdfScreen(strings, back, home, bottomBar) }
    composable(Routes.PdfToImages) { PdfToImagesScreen(strings, back, home, bottomBar) }
    composable(Routes.PdfToText) { PdfToTextScreen(strings, back, home, bottomBar) }
    composable(Routes.ExtractImages) { ExtractImagesScreen(strings, back, home, bottomBar) }

    composable(Routes.EditPdf) {
        EditPdfScreen(
            strings = strings,
            onBack = back,
            onHome = home,
            bottomBar = bottomBar,
            onOpenWorkspace = { docId -> navController.navigate(Routes.editWorkspace(docId)) },
            onOpenTool = { route -> navController.navigate(route) }
        )
    }
    composable(
        Routes.EditWorkspace,
        arguments = listOf(navArgument("docId") { type = NavType.LongType })
    ) { entry ->
        EditWorkspaceScreen(
            documentId = entry.arguments?.getLong("docId") ?: 0L,
            strings = strings,
            onBack = back,
            onHome = home
        )
    }
    composable(Routes.Watermark) { WatermarkScreen(strings, back, home) }
    composable(Routes.SignPdf) { SignPdfScreen(strings, back, home) }
    composable(Routes.PageNumbers) { PageNumbersScreen(strings, back, home) }
    composable(Routes.Redact) { RedactScreen(strings, back, home) }
    composable(Routes.RotatePages) { RotatePagesScreen(strings, back, home) }
    composable(Routes.ProtectPdf) { ProtectPdfScreen(strings, back, home) }
    composable(Routes.UnlockPdf) { UnlockPdfScreen(strings, back, home) }
    composable(Routes.Metadata) { MetadataScreen(strings, back, home) }
    composable(Routes.PdfInfo) { PdfInfoScreen(strings, back, home) }
    composable(Routes.OptimizePdf) {
        OptimizePdfScreen(strings, back, home, onOpenCompress = { navController.navigate(Routes.CompressPdf) },
            onOpenFlatten = { navController.navigate(Routes.FlattenPdf) },
            onOpenLinearize = { navController.navigate(Routes.Linearize) },
            onOpenMetadata = { navController.navigate(Routes.RemoveMetadata) }
        )
    }
      composable(Routes.Overlay) { GenericToolScreen("Overlay PDFs", strings, back, home, "Overlay pages of two documents onto each other is available through Merge with transparency unsupported.") }
}
