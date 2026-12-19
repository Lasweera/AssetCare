import 'package:flutter/material.dart';

/// The web's colours and shapes, so the two look like one product.
const navy = Color(0xFF13294B), blue = Color(0xFF2557D6), amber = Color(0xFFB45309);

ThemeData appTheme(Brightness brightness) {
  final light = brightness == Brightness.light;
  final scheme = ColorScheme.fromSeed(brightness: brightness, seedColor: blue).copyWith(
    primary: light ? blue : const Color(0xFF8FB4FF),
    onPrimary: light ? Colors.white : const Color(0xFF06214F),
    secondaryContainer: light ? const Color(0xFFDEE7FC) : const Color(0xFF223A6B),
    onSecondaryContainer: light ? navy : const Color(0xFFDCE6FF),
    surface: light ? const Color(0xFFF4F6F8) : const Color(0xFF0E131A),
    onSurface: light ? const Color(0xFF1B2432) : const Color(0xFFE6EAF0),
    onSurfaceVariant: light ? const Color(0xFF5B6676) : const Color(0xFF9EABBD),
    outlineVariant: light ? const Color(0xFFE1E6EC) : const Color(0xFF2A3441),
  );
  final card = light ? Colors.white : const Color(0xFF171E28);
  final heading = light ? navy : const Color(0xFFDBE8FF);
  final rounded = RoundedRectangleBorder(borderRadius: BorderRadius.circular(12));
  OutlineInputBorder field(Color color, [double width = 1]) =>
      OutlineInputBorder(borderRadius: BorderRadius.circular(12), borderSide: BorderSide(color: color, width: width));
  final base = ThemeData(colorScheme: scheme);
  return base.copyWith(
    scaffoldBackgroundColor: scheme.surface,
    textTheme: base.textTheme.copyWith(
      headlineMedium: base.textTheme.headlineMedium?.copyWith(fontWeight: FontWeight.w700, color: heading),
      headlineSmall: base.textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.w700, color: heading),
      titleMedium: base.textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w700, color: heading),
    ),
    appBarTheme: AppBarTheme(
      backgroundColor: scheme.surface,
      foregroundColor: heading,
      surfaceTintColor: Colors.transparent,
      centerTitle: false,
      // Sizes are not filled in yet here, so this one is given.
      titleTextStyle: TextStyle(fontSize: 22, fontWeight: FontWeight.w700, color: heading),
    ),
    cardTheme: CardThemeData(
      elevation: 0,
      color: card,
      clipBehavior: Clip.antiAlias,
      margin: const EdgeInsets.symmetric(vertical: 4),
      shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(16), side: BorderSide(color: scheme.outlineVariant)),
    ),
    listTileTheme: ListTileThemeData(iconColor: scheme.primary),
    dividerTheme: DividerThemeData(color: scheme.outlineVariant, space: 1),
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: card,
      border: field(scheme.outlineVariant),
      enabledBorder: field(scheme.outlineVariant),
      focusedBorder: field(scheme.primary, 2),
    ),
    filledButtonTheme:
        FilledButtonThemeData(style: FilledButton.styleFrom(minimumSize: const Size(64, 48), shape: rounded)),
    outlinedButtonTheme:
        OutlinedButtonThemeData(style: OutlinedButton.styleFrom(minimumSize: const Size(64, 48), shape: rounded)),
    floatingActionButtonTheme: FloatingActionButtonThemeData(
        backgroundColor: scheme.primary, foregroundColor: scheme.onPrimary, shape: rounded),
    navigationBarTheme: NavigationBarThemeData(
        backgroundColor: card, surfaceTintColor: Colors.transparent, indicatorColor: scheme.secondaryContainer),
    snackBarTheme: const SnackBarThemeData(behavior: SnackBarBehavior.floating),
  );
}

/// The app icon, a shield with a tick, as shown before sign-in.
class BrandMark extends StatelessWidget {
  const BrandMark({super.key});

  @override
  Widget build(BuildContext context) => Align(
        alignment: Alignment.centerLeft,
        child: Container(
          padding: const EdgeInsets.all(14),
          decoration: BoxDecoration(color: navy, borderRadius: BorderRadius.circular(18)),
          child: const Icon(Icons.verified_user, size: 40, color: Colors.white),
        ),
      );
}

/// An icon on a soft square, for figures and menu rows.
class IconBadge extends StatelessWidget {
  const IconBadge(this.icon, {super.key});
  final IconData icon;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Container(
      padding: const EdgeInsets.all(8),
      decoration: BoxDecoration(color: scheme.secondaryContainer, borderRadius: BorderRadius.circular(10)),
      child: Icon(icon, size: 20, color: scheme.primary),
    );
  }
}
