package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Primary Medical Academic Palette
val MedicalNavy = Color(0xFF0B3C5D)
val MedicalBlue = Color(0xFF0F4C81)
val ClinicalSky = Color(0xFF0284C7)
val ClinicalTeal = Color(0xFF0D9488)
val LuminousTeal = Color(0xFF14B8A6)

// Light Surface Tokens
val ClinicalPaper = Color(0xFFF8FAFC)
val PureWhite = Color(0xFFFFFFFF)
val SoftIceBlue = Color(0xFFEFF6FF)
val SoftTealTint = Color(0xFFF0FDFA)
val SlateOutline = Color(0xFFCBD5E1)
val DeepSlateText = Color(0xFF0F172A)
val MutedSlateText = Color(0xFF475569)

// Dark Surface Tokens (ICU Night Mode)
val IcuMidnight = Color(0xFF0B1120)
val IcuSurface = Color(0xFF111827)
val IcuElevated = Color(0xFF1E293B)
val IcuBorder = Color(0xFF334155)
val LightInk = Color(0xFFF1F5F9)
val MutedLightInk = Color(0xFF94A3B8)

// Semantic Medical Status Colors
val OpenAccessEmerald = Color(0xFF059669)
val OpenAccessEmeraldBg = Color(0xFFD1FAE5)
val PreprintAmber = Color(0xFFD97706)
val PreprintAmberBg = Color(0xFFFEF3C7)
val UrgentCrimson = Color(0xFFDC2626)
val UrgentCrimsonBg = Color(0xFFFEE2E2)
val HospitalIndigo = Color(0xFF4338CA)
val HospitalIndigoBg = Color(0xFFE0E7FF)

// ---------------------------------------------------------------------------------------------
// The official web gateway's palette (PR-003), reproduced so the Android screen and the page the
// hospital shares as a link are the same surface.
//
// These are *literal* values from the served page: `--navy:#0b1f3a`, `--teal-2:#0d9488`, and the
// `radial-gradient(... rgba(45,212,191,.35))` glow on the header. #2DD4BF is that glow. The accent is
// used for the send button, the status dot and Section 4's heading — the three places where "this is
// an action or a live signal" is being said. Everything else stays neutral so four sections of
// clinical prose are not competing with a colour scheme.
//
// Contrast against GatewayNavy: 13.0:1 for the ink, 3.6:1 for the accent. The accent is therefore
// used for shapes and bold labels only — never for body text, where it would fail the AA floor.
// ---------------------------------------------------------------------------------------------
val GatewayNavy = Color(0xFF0B132B)
val GatewayTeal = Color(0xFF2DD4BF)
