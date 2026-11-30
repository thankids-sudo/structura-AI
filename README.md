# Structura AI

Android app for structural design to Indian Standards. It has four modules, built one phase at a time:

| # | Module | Codes | Status |
|---|--------|-------|--------|
| 1 | **RCC Design**: beam, slab, column, footing, BBS | IS 456, IS 875, IS 1893, SP 16 | Done |
| 2 | **Steel Design**: beams, columns, tension members, connections, checks from 3D Studio | IS 800, IS 808, IS 4923 | Done |
| 3 | **FEM Analysis + AI**: 3D frame FEM (RFEM-style), N/V/M diagrams, deformed shape, AI result check | Direct stiffness method, IS 1893 | Done |
| 4 | **Drawing → Structure AI**: DXF / PDF / photo plan, grid/column layout, take-down, sizing, BOQ hand-over | IS 456, IS 875, IS 13920 | Done |

See [`docs/ROADMAP.md`](docs/ROADMAP.md) for the step-by-step build plan.

## Project layout

```
structura-ai/
├── core/                     Pure-Kotlin design engine (no Android). Unit-tested on JVM.
│   └── src/main/kotlin/com/structura/core/
│       ├── codes/IS456.kt     Constants, Table 19, Table 20, Fig. 23 steel curve, Cl. 23.2.1 deflection
│       ├── fem/               3D frame FEM: Model, FrameSolver, Generators (beam / portal / space frame), FemReport (CSV)
│       ├── drawing/           UCS drawing model, BeamDetailer (elevation + section A-A), DxfWriter (AutoCAD R12)
│       └── rcc/
│           ├── BeamDesign.kt  Limit-state beam design: singly/doubly, shear, deflection, detailing checks
│           └── BeamReport.kt  Plain-text design note (share via WhatsApp / e-mail)
├── app/                      Android app (Kotlin, Jetpack Compose, Material 3, minSdk 26)
│   └── src/main/java/com/structura/app/
│       ├── MainActivity.kt    Navigation host
│       └── ui/home, ui/rcc, ui/theme
├── tools/verify_beam.py      Independent hand-calculation used to set the unit-test expected values
└── docs/ROADMAP.md
```

All the code-specific logic lives in `:core`, so the same engine can later serve a web app or an API.

## Install on a phone

**Latest APK (direct link):** https://github.com/thankids-sudo/structura-ai/releases/latest/download/StructuraAI.apk

Every push to `main` builds the APK, signs it with the fixed key in `keystore/`, checks it with `apksigner`, and publishes it as a GitHub Release. All builds share one signature and a rising version number, so each new APK installs over the previous one as an update.

## Build & run

1. Open the folder in **Android Studio (Koala 2024.1 or newer)**. It downloads Gradle 8.9 and AGP 8.5.2 on first sync.
2. Run the engine tests: `./gradlew :core:test`
3. Install on a phone or emulator: `./gradlew :app:installDebug`, or press ▶ in Android Studio.

To build an APK: `./gradlew :app:assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`

## Phase 1: what the beam design does

Inputs: b, D, cover, bar diameters, span, support type (simply supported / continuous / cantilever), M-grade, Fe-grade, and either a factored UDL or Mu and Vu directly.

Every check carries its clause:

| Check | Clause |
|-------|--------|
| xu,max/d, Mu,lim, singly / doubly reinforced Ast & Asc | Cl. 38.1, Annex G-1.1 / G-1.2 |
| Compression steel stress fsc from the design stress-strain curve | Cl. 38.1(e), Fig. 23 (matches SP 16 Table A) |
| Min / max tension steel, max compression steel | Cl. 26.5.1.1(a), (b), 26.5.1.2 |
| Clear spacing of bars | Cl. 26.3.2(a) |
| Nominal cover, concrete grade | Cl. 26.4, Table 16; Cl. 6.1.2, Table 5 |
| τv, τc (Table 19, interpolated), τc,max | Cl. 40.1, 40.2, Tables 19 & 20 |
| Stirrup design, minimum shear steel, max spacing, fy ≤ 415 for stirrups | Cl. 40.4(a), 26.5.1.6, 26.5.1.5 |
| Span/depth with kt, kc and the > 10 m reduction | Cl. 23.2.1, Fig. 4 & 5 |

### Assumptions to know about

- **Fig. 4 / Fig. 5 (kt, kc)** use the standard closed-form curve fits, not values read off the graph. They agree with the figure to about ±3 %.
- **Table 19 / 20 at an intermediate grade** (e.g. M22) use the next *lower* tabulated grade. This is conservative; the code gives no rule for interpolating between grades.
- Bars are assumed to be **in one layer**. If they don't fit, the spacing check fails and asks for two layers. In that case d has to be recomputed; automatic two-layer d is a Phase 1.1 item.
- Exposure is taken as **moderate**.

## RCC member design (IS 456:2000)
- **Beams:** singly, doubly and flanged T/L beams (Annex G-2.2; flange-width check Cl. 23.1.2; deflection with the Fig. 6 reduction). Bars that don't fit one layer go into two layers automatically (Cl. 26.3.2(b)) and d is recalculated to the bar centroid.
- **Slabs:** one-way, cantilever, two-way simply supported (Table 27) and two-way restrained (Table 26). Includes minimum steel, spacing, maximum bar size, shear with the slab factor k (Cl. 40.2.1.1) and deflection.
  - **Table 26 (corners held down):** all 9 edge cases; bottom steel from αx+, αy+; top steel over continuous edges from αx−, αy− (bars extended 0.3·lx, Annex D practice / SP 34).
  - **Corner torsion steel:** 3/4·Ast,x in 4 layers over lx/5 where both edges are discontinuous (D-1.8), half where one is (D-1.9), none where both are continuous (D-1.10). The BBS adds marks S3/S4 (top bars) and S5 (torsion mesh).
  - Deflection basic l/d: 26 (continuous) only when both long edges are continuous, otherwise 20 (conservative for end panels). ly/lx is clamped to 2.0; above that design as one-way.
- **Columns:** slenderness (Cl. 25.1.2), minimum eccentricity (Cl. 25.4), additional moments with the k reduction for slender columns (Cl. 39.7). Uniaxial capacities come from strain compatibility (parabolic-rectangular concrete, Fig. 23 steel, εcu reduced when the whole section is in compression, Cl. 39.1). Then the biaxial check (Cl. 39.6) and tie rules (Cl. 26.5.3).
- **Isolated footings:** plan size from SBC, moments at the column face, depth iterated for flexure, one-way shear and punching (ks·0.25√fck), central band, minimum steel, development length.
  - **With column moments:** service ML / MB enlarge the plan until qmax = P/A + 6ML/(BL²) + 6MB/(LB²) ≤ SBC and qmin ≥ 0 (no tension). Flexure and one-way shear integrate the factored trapezoidal pressure on the heavier side; punching uses average qu (moment transfer, Cl. 31.6.2.2, flagged).

## Branding
- Logo source: `docs/branding/structura_logo_original.png`; Play Store icon `docs/branding/playstore_icon_512.png`.
- Launcher: `res/mipmap-*/ic_launcher*.png` and adaptive icon `mipmap-anydpi-v26` (background #1A273A). In-app logo: `res/drawable-nodpi/structura_logo.png`.
- **Bar bending schedule** for every member, exported as CSV. Shape-specific cut lengths use IS 2502 bend deductions (90° = 2φ, 135° = 3φ) and unit weight d²/162; every row lists its formula.

## Steel member design (IS 800:2007, limit state)
- **Sections:** ISMB / ISHB / ISMC (IS 808 nominal dimensions), SHS / RHS (IS 4923), CHS and custom rolled or welded I-sections. Properties are computed without root fillets, so A and I come out 1–4 % below the tables; for example, ISMB 300 Izz is within 3 % of IS 808 (checked in tests).
- **Classification:** Table 2.
- **Tension (Cl. 6):** gross yielding and net rupture with holes, plus the L/r ≤ 400 check.
- **Compression (Cl. 7.1.2):** buckling classes from Table 10 and fcd from the Perry–Robertson formula. Verified against Table 9(b): 118 MPa at KL/r 100, fy 250.
- **Beams:**
  - Laterally supported Md ≤ 1.2·Ze·fy/γm0 (Cl. 8.2.1).
  - Lateral-torsional buckling with the Annex E simplified Mcr and χLT (Cl. 8.2.2).
  - Shear Vd and high-shear moment reduction (Cl. 8.4, 9.2.2); web d/tw ≤ 67ε.
  - Service deflection span/240, /300 or /360 (Table 6).
- **Beam-columns:** section check (Cl. 9.3.1.3) and the two member-buckling interaction equations with Ky, Kz and KLT (Cl. 9.3.2.2).
- **Connections:**
  - Bearing bolts 4.6 / 8.8: shear and bearing (kb), pitch, edge distance, long-joint flag (Cl. 10.3).
  - Fillet welds: fwd, effective length, minimum size (Table 21) and maximum size (Cl. 10.5).

### Steel checks from 3D Studio (RFEM "steel design add-on" style)
- **Assign:** Member tool → Section "IS 808 rolled" (ISMB / ISHB / ISMC) or SHS / RHS / CHS, Material "Steel" with grade E250 / E350 (IS 2062).
- **Run:** ▶ Analyse is optional — "⚙ Steel checks" analyses every IS 456 Table 18 ULS combination itself and checks each steel member with `SteelModelCheck.check` (core/steel/SteelModelCheck.kt).
- **Forces used:** largest compression (or tension), |Mz,major| (FEM My), |My,minor| (FEM Mz) and |V| along the member, combined conservatively even if they occur at different stations.
- **Checks:** class (Table 2), beam-column Cl. 9.3.1.3 + 9.3.2.2 (or tension + bending Cl. 9.3.1.3), LTB Cl. 8.2.2, shear Cl. 8.4. The governing combination is kept per member.
- **Lengths:** K = 0.65 / 0.8 / 1.0 / 1.2 / 2.0 applied to node-to-node length about both axes; LLT/L = 0 (restrained) … 1.2. Split members at bracing points to shorten L.
- **Output:** members coloured by η in 3D (red > 1.0), sortable table, tap for the full clause-by-clause check sheet; section 11 of the HTML report and `steelChecksIS800` in Engineering JSON.
- FEM section mapping: `SteelModelCheck.femSection` puts the IS 808 major axis (Izz) in FEM Iy — web vertical, gravity bending = major axis.

## Drawing → Structure AI (Phase 4)
Home → "Drawing → Structure AI". Code: `core/plan/` (DxfReader, PlanRecognizer, PlanToStructure, SamplePlan) and `app/ui/plan/PlanScreen.kt`.
- **Input:** ASCII DXF (AutoCAD SAVEAS → DXF). Reads LINE, LWPOLYLINE, POLYLINE, CIRCLE and INSERT (blocks expanded with scale/rotation; entities on layer 0 take the insert's layer). Units from `$INSUNITS`, otherwise > 200 units ⇒ mm.
- **Columns:** closed rectangles or circles 150–1500 mm. If any layer name contains `COL`, only those layers are used — keep columns on a COLUMN layer for clean results.
- **Grid:** column centres clustered within 300 mm into numbered (1, 2, …, along X) and lettered (A, B, …, along Y; I and O skipped) lines, snapped to GRID/AXIS layer lines when present. One column per intersection; origin at A1.
- **Beams:** between consecutive columns on each grid line, up to the max span (default 10 m). Tap a column to remove it and the beams are re-proposed.
- **Sizing (preliminary):**
  - Slab t = largest short span / 32, ≥ 125 mm.
  - Beam D = span/12 (25 mm steps, ≥ 300); b = 230 (D ≤ 450) else 300 mm.
  - Columns: tributary area × (slab + finishes + LL) + beam self-weight + walls on typical floors + column self-weight, summed from the roof. Pu = 1.5 ΣP × 1.1 / 1.25 / 1.5 (interior / edge / corner, for moment), Ag from Cl. 39.3 with p = 1 %; drawn short side kept (≥ 300 mm, IS 13920), long side deepened.
- **Model:** fixed at foundation top, first lift = plinth + storey height, beams at every floor, slab DL and LL distributed to beams by the floor-load tool (45° / one-way), walls as beam UDL. Opens in 3D Studio for analysis, RCC/steel checks and reports.
- **Quantities:** concrete in slabs / beams (below slab, clear spans) / columns, shuttering, built-up area, and steel by allowance (80 / 130 / 180 kg/m³) — replace with BBS after detailed design. CSV export.

## Loads (IS 875 Part 1 & 2)
Home → RCC → "Loads — IS 875 Part 1 & 2" (`core/loads/IS875.kt`, `ui/loads/LoadsScreen.kt`): imposed loads by occupancy (Table 1, roofs Table 2), unit weights (Table 1; concrete per IS 456 Cl. 19.2.1), slab DL and wu, wall line load with plaster, partition allowance max(1.0, w/3) (Cl. 3.1.2), live-load reduction by floors carried (Cl. 3.2.1, Table 3 — also applied in the plan take-down), IS 456 Table 18 combinations.

## AI result check (3D Studio)
"✦ Review" (`core/fem/ResultCheck.kt`) analyses all ULS combinations + DL+LL service and reports, with clauses: missing supports/free nodes/self-weight/LL/lateral case or combination (incl. 0.9DL ± 1.5WL), equilibrium, uplift, columns in tension under gravity, beams carrying large axial force, idle members, deflection > span/250 (service, or ULS ÷ 1.5), drift > 0.004 h (IS 1893 Cl. 7.11.1), near-mechanism, span/depth > 20, beam b < 200, slender columns (lex/D > 12), columns < 300 mm. Tap a finding to select the member.

## Section table import (IS 808 / SP 6(1))
Steel screen → "↑ Import section table (CSV)"; "Template" shares the header. Columns: name, family (I, CHANNEL, SHS, RHS, CHS, WELDED_I), h, b, tf, tw (mm) and optional A, Izz, Iyy, Zez, Zpz, Zey, Zpy, J in mm units or with _cm2/_cm3/_cm4 suffix. The file is kept on the phone and reloaded at start; imported names override built-ins and appear in the steel screen and the Studio section picker (`core/steel/SectionTableImport.kt`). Angles are skipped (not yet designable).

## Plans from PDF / photo
Drawing → Structure → "↑ PDF plan" (first page, rendered at 2400 px) or "↑ Photo / scan". `core/plan/PlanImageReader.kt`: adaptive threshold (window ≈ image/40) → closing (fills hatching) → opening (removes walls/text thinner than ≈ image/200) → connected components that are compact (aspect ≤ 3.5), well filled (≥ 60 %) and of similar size → columns. Enter the span between grid lines 1 and 2 and tap Apply scale; the rest is the same as DXF. Photos must be square-on; accuracy ± 1 px.

## BOQ hand-over (EstimateX / JAUEstimate)
After "Take-down & sizes": "SOR codes & rates" (saved on the phone) then
- **BOQ Excel** — Abstract (SUMIF from Measurement × rate = amount, total), Measurement (Nos × L × B × D formulas per column group, beam, panel; shuttering; steel by allowance), Info. Bordered cells, A4 landscape.
- **EstimateX JSON** — `schema: structura-ai/boq-v1`: items with key, sorCode, description, unit, quantity, rate, amount and the measurement rows.
Superstructure only (no foundations, masonry, finishes); steel by allowance until the BBS is made.

## STAAD-workflow parity (CEE 330L) — see docs/CEE330L_MAPPING.md
- **Members:** truss (axial only), tension-only (iterative), point moments at any distance (exact split), parametric T / I / channel / circle / triangle / angle sections with Iω, ISA and JIS angles, ACI Ec option.
- **Supports & model:** roller about a chosen axis, elastic springs kx ky kz, 2D plane (XZ) mode; rotations with no stiffness (truss joints) are held automatically, as in STAAD.
- **STATIC CHECK:** ΣF and ΣM about the origin, applied vs reactions, shown after every analysis ("Σ table").
- **Generators:** translational repeat (steps, spacing list, link — storeys, bays, verandas), Fink roof truss, Pratt bridge truss.
- **Lateral loads:** IS 1893 equivalent static (Ta, Ah, VB = Ah·W, Qi ∝ Wi·hi²) and IS 875-3 wind (k2 Table 2, pd, F = Cf·pd·Ae) as case WL.
- **Warping torsion:** for I / channel / T / angle sections (Iω > 0) switch "Warping fixed i / j" in the member editor; torsional stiffness becomes GIt / (L − tanh(λL)/λ) etc. (λ = √(GIt/EIω)), and the editor shows the bimoment and St Venant / warping torque split after analysis.
- **Single angles (IS 800):** Steel → "Single angle" or any ISA / JIS angle member in Studio → ⚙ Steel checks: tension (yielding, rupture α·An·fu/γm1 with α 0.6/0.7/0.8 by bolt count), compression by Cl. 7.5.1.2 (λe = √(k1 + k2λvv² + k3λφ²), Table 12, curve c), Table 2 classification, slenderness 180 / 400. rvv from the principal axes (60×60×6: 11.8 mm vs 11.7 tabulated). Block shear not included.
- **Seismic X and Y:** "≋ IS 1893 / wind" → "EX + EY (100 % + 30 %)" writes cases EX and EY with ±5 % accidental eccentricity (storey force shifted off the centre of mass so the storey torque = Q·0.05·b, Cl. 7.8.2). Analyse then runs the 25 combinations 1.5(DL+LL), 1.2(DL+LL±EL), 1.5(DL±EL), 0.9DL±1.5EL with EL = ±EX ± 0.3EY and ±EY ± 0.3EX (Cl. 6.3.4.1).
- **Warping continuity:** "Continuous i / j" in the member editor shares a 7th (warping) DOF at that node between all members marked so — e.g. a continuous I-beam over a support or a column spliced through a floor. The node inspector shows the warping θ. Angled joints assume full warping transfer (as RFEM); detail them accordingly.
- **Imperial input:** Studio chip "Units: m·kN / ft·kip" switches node coordinates, snap, nodal / member / floor loads and the node inspector to ft, kip, kip/ft, psf, in; the model is still stored and analysed in SI.
- **Inclined supports:** node editor → "Incline about Y (°)": restraints and springs act along the rotated axes; reactions are reported in global axes.
- **Benchmarks:** B1 pitched portal, B2 Fink, B3 Pratt, B4 3-storey building — CI tests `Cee330lBenchmarksTest` and Studio templates.

## Home — Workbench (UCS space)
`ui/home/WorkbenchHome.kt` (design option C, canvas "Structura AI — UCS hub home screen options"). The project currently open (`DesignSession.currentModel`, kept in step with 3D Studio; a 3-storey sample at first start) is drawn live in a dark UCS space with view presets 3D / XY / XZ / YZ. Phases are docked around it: **Design** rail (01 RCC, 02 Steel) on the left, **Model** rail (03 FEM, 04 Plan, 05 STAAD) on the right; each opens a sheet of its tools. The bottom bar runs **Analyse** (all IS 456 / IS 1893 combinations, static check, IS 800 η colouring of steel members), **AI review**, **Design** and **Report** (HTML) on the model in place; the status strip shows the residuals and the AI verdict. Units chip switches m·kN / ft·kip.

## Projects
App start → **Projects** (`app/project/`): create a project (name, client / department, location, engineer; start from empty, portal frame, 3-storey building or roof-truss shed) or open / continue / delete a saved one. Each project is one JSON in the app's files (`files/projects/<id>.json`) with its 3D model and the last inputs of every design module; it autosaves on every Studio change and design run. Tap the project name on the Workbench to switch.

## Roof and wall design (Workbench → Roof / Walls rails)
One generic screen (`ui/design/DesignModuleScreen.kt`, modules in `DesignModules.kt`) runs each engine, shows the report on screen and exports it as an **A4 PDF** (`report/PdfExport.kt`: B&W serif, project header, numbered footer, bordered tables, check sheet with clauses, line-drawn figures).
- **Roof truss** (`core/roof/RoofTruss.kt`): Fink, Pratt, Howe, Fan; IS 875-1 sheeting/services, IS 875-2 roof live load 0.75 − 0.02(θ − 10) ≥ 0.4, IS 875-3 wind normal to the slopes (Cpe windward / leeward, Cpi); pin-jointed FEM for 1.5(DL+LL), 1.5(DL+WL), 0.9DL+1.5WL, 1.2(DL+LL+WL) (IS 800 Table 4); lightest ISA per group (top chord, bottom chord, web struts, web ties) by tension / block shear / single-angle compression, slenderness 180 / 250 / 350 by force type (Table 3); ISMC purlins (biaxial, uplift LTB, shear, span/180). Opens in 3D Studio.
- **Self-supported corrugated roof** (`core/roof/ArchRoof.kt`): custom trapezoidal profile (depth, pitch, crest, trough, t) → thin-wall properties per metre, Winter effective width (IS 801); circular two-pinned arch, full and half-span live load (0.75 − 0.52(h/l)²), wind by thirds; elastic in-plane buckling λcr and amplification 1/(1 − 1/λcr); N/Aeff + M/Zeff ≤ fy/γm0; thrust for ties; deflection span/180.
- **Retaining wall** (`core/walls/RetainingWall.kt`): Rankine Ka with surcharge; IS 456 Cl. 20.1 (0.9Mr ≥ 1.2Mo,earth + 1.4Mo,surcharge) and Cl. 20.2 (0.9μW ≥ 1.4H); middle third and SBC; base auto-sized; stem, heel and toe flexure and shear, distribution steel.
- **Counterfort wall** (`core/walls/CounterfortWall.kt`): same stability checks including the counterfort weight; stem and heel as slabs continuous between counterforts (wl²/12 at supports, wl²/16 mid-span), toe cantilever, counterfort as a T-beam cantilever with lever arm normal to the inclined back face, horizontal and vertical ties; section and plan figures.
- **Truss connections** (`core/roof/TrussDetail.kt`): single or double angles (IS 800 Cl. 7.5.2, tack bolts Cl. 7.8.1); bolts per member end from IS 800 Cl. 10.3 bolt value (minimum 2), pitch 2.5d and edge 1.5d₀ (Cl. 10.2); joint sketches in the PDF report and a DXF detail sheet (elevation + one view per joint, layers S-STEEL / S-BOLT) via "↓ DXF".
- **3D design scenes** (`core/viz`, `app/ui/viz/SceneView.kt`): each design module returns a `Scene3D` (prisms, bars, arrows, dimensions, each tagged with a construction stage); the viewer animates the build-up, then lets you rotate (one finger), pan and zoom (two fingers), switch layers and X-ray, and open full screen.
- **Gusset checks and welded option**: gusset yield on the Whitmore width (30° spread, IS 800 Cl. 6.2) and block shear round the bolt line (Cl. 6.4.1); "Welded" connection designs balanced heel/toe fillet welds (Cl. 10.5.7, Table 21 minimum size) and draws them in the joint sketches and DXF.
- **Walls** (`core/walls/Walls.kt`): load-bearing masonry (IS 1905: hef by restraint, SR ≤ 27, ks Table 9, ka, kp, fb from Table 8 entered by the user), RCC wall (IS 456 Cl. 32.2.5 Puw = 0.3(t − 1.2e − 2ea)fck, minimum steel Cl. 32.5), compound wall (wind, masonry tension at base, overturning, sliding, base pressure).
- Workbench **Report** now exports the frame analysis as PDF (model sketch, static check, reactions, envelope, IS 800 checks, AI review).

## FEM analysis (RFEM-style 3D frame)

- 6 DOF per node, Euler–Bernoulli members, rigid joints, linear static, direct stiffness method, Cholesky solver.
- **Global axes:** X, Y horizontal, **Z up** (gravity −Z).
- **Member local axes (as in RFEM):** x along i→j; on beams y is horizontal and **z points down**, so sagging gives **+My**. Columns: y = global Y. Member rotation β is supported.
- **Loads:** nodal forces/moments, uniform and concentrated member loads (global or local directions), self-weight (γA), in load cases DL / LL / WL.
- **Member end hinges** (moment releases, by static condensation) — e.g. beams simply supported on columns.
- **Combinations:** IS 456 Table 18 limit-state set — 1.5(DL+LL), 1.2(DL+LL±WL), 1.5(DL±WL), 0.9DL±1.5WL — plus service cases; the member envelope covers all ULS combinations.
- **Live loads:** tap a node in the 3D view and drag Fx/Fy/Fz sliders; the frame re-solves and the deformed shape animates (loads applied this way are added at ×1.0 to whichever combination is shown and are not part of the ULS envelope).
- **Results:** node displacements, support reactions, member end forces, N / Vy / Vz / Mt / My / Mz at any number of stations, and the exact deflected shape (Hermite + fixed-end UDL term).
- **Checks:** equilibrium ΣR + ΣF = 0 shown on screen (as in RFEM), and a mechanism is reported with the node and DOF that are free.
- **Templates:** continuous beam, 2D portal frame (bays × storeys), 3D space frame (bays X × bays Y × storeys).
- **Export:** CSV of all results (opens in Excel). "Design this beam" sends the critical beam's My/Vz (×1.5) to the IS 456 beam designer.
- **Verified against closed-form results** in `FrameSolverTest`: cantilever PL³/3EI, simply supported 5wL⁴/384EI and wL²/8, fixed–fixed wL²/12 and wL²/24, two-span support moment wL²/8 and central reaction 1.25wL, PL/4 and PL³/48EI, Pab/L, hinged member = simply supported, combination superposition, portal frame symmetry and equilibrium.

## 3D Studio (model editor)

Same workflow as the Structura AI web version:
- **Tools:** Select, Node, Member (chain drawing), ½ Split, Fix, Pin, Load (Fx/Fy/Fz), Member load (q along global Z), Delete.
- **Work plane** XY / XZ / YZ with offset and snap. Tapping the grid places snapped nodes; coincident nodes merge automatically.
- **Views:** 3D isometric, Top XY, Front XZ, Right YZ. Drag to orbit, pinch to zoom.
- **Undo / Redo** (80 steps), **Model check**, **Save / Open project** (`*.structura.json`, plain JSON), **HTML report** (open in a browser and use Print ▸ Save as PDF).
- **Edit a selection:** node coordinates and support type; member section b × D and hinges at i / j; clear loads.
- **Analysis:** IS 456 Table 18 combinations, ULS envelope, animated deformed shape, N/V/M diagrams, and **global buckling λcr** with the animated mode shape. Buckling uses a consistent geometric stiffness, 4 elements per member and inverse iteration, and is verified against Euler's π²EI/4L² cantilever.

### Batch A additions
- **Beam theory:** Euler–Bernoulli or **Timoshenko** (shear deformable). Φ = 12EI/(G·As·L²) is applied to stiffness and point-load fixed-end forces. This matters for FRP, where G/E is low. Verified: cantilever PL³/3EI + PL/(G·As), and simply supported UDL 5wL⁴/384EI + wL²/(8G·As).
- **Sections:** rectangle, CHS, SHS and RHS, all from dimensions, plus a catalogue: steel IS 4923 SHS/RHS, IS 1161 CHS, and typical GFRP tubes. Shear areas and Bredt torsion constants are included. Properties assume sharp corners; verify them against the code tables or the manufacturer.
- **Materials:** concrete (IS 456 E = 5000√fck), steel E250, GFRP (illustrative E 23 GPa / G 3.5 GPa / γ 19) and custom E/G/γ.
- **Semi-rigid joints:** rotational springs (kN·m/rad) at member ends, by 16-DOF static condensation; a hinge is a spring of 0. Verified: k = 2EI/L gives an end moment of wL²/24.
- **Modal analysis:** consistent mass matrices and subspace iteration. Output: frequencies, periods, mass participation X/Y/Z with cumulative %, and animated mode shapes. Mass = self-weight + DL + 0.25 or 0.5 LL (IS 1893 Table 10). Verified against the cantilever (1.875²) and simply supported (π²) beam frequencies.

### Batch B additions
- **Member loads:** uniform, partial (a → b) and trapezoidal or triangular, in global X/Y/Z or local z. Fixed-end forces come from exact Gauss integration of the point-load solution; internal forces are exact by statics. Verified: triangular load gives wL/6, wL/3 and wL²/(9√3); partial UDL reactions; deflection matches a subdivided model.
- **Rigid end offsets** at i and j (joint zones), using a rigid-arm transformation. Loads on the arms go straight to the node. Verified: cantilever with an offset gives δ = P·Lf³/3EI. Buckling and modal analyses use the full member length.
- **Q4 flat-shell panels** (slabs, walls, FRP plates): membrane + Reissner–Mindlin plate, with 1-point transverse shear plus t²/h²-scaled stabilisation, 6 DOF/node, normal pressure and self-weight. Results: mean normal deflection, N, M and max face stress at the centroid.
  - **Panel tool:** tap 4 corners.
  - **Panel mesh:** splits a panel into nx × ny and splits beams along its edges so they stay connected.
  - Verified against Timoshenko's square plate: simply supported 0.00406 qa⁴/D and clamped 0.00126 qa⁴/D, within 4 % on an 8 × 8 mesh.
- **Indian Standards · Load assumptions** screen:
  - Floor area load calculator (DL, LL by occupancy, factored load, seismic weight).
  - Slab → beam load transfer (one-way / two-way equivalent UDL).
  - Quick reference for IS 875 Parts 1/2/3/5, IS 456 Table 16/18, IS 1893 and IS 800.

### Batch C additions
- **Floor load tool (STAAD-style):** an area load q (kN/m²) on a bay (tap 4 corners) or on a whole level (tap any node on it; every rectangular bay enclosed by beams is found automatically). It is distributed as two-way 45° (triangles and trapezoids) or one-way (q·lx/2 on the long beams); Auto picks one-way when ly/lx > 2. Edges made of several members are handled, and the total transferred is always q × area. The results are stored as ordinary member loads.
- **{ } Engineering JSON:** the full model plus results for every combination (displacements, reactions, end forces, internal-force stations, panels), the ULS envelope, buckling and modal results, in one machine-readable file.
- **# STAAD .std export:** a STAAD.Pro input file with joints, members, shells, materials, properties (PRIS / TUBE / PIPE), betas, offsets, supports, releases and springs, load cases (SELFWEIGHT, JOINT, MEMBER UNI/TRAP/CON, ELEMENT PR) and IS 456 combinations, using SET Z UP. Check the import in STAAD.Pro before running.

### Seismic — IS 1893 (Part 1):2016 response spectrum
- Inputs: zone factor Z (II–V), importance factor I, response reduction factor R, soil type I/II/III, and how Ta is taken (RC / steel MRF formula, 0.09h/√d, or modal T1). Seismic weight is DL + 25 % or 50 % of LL.
- Sa/g follows Cl. 6.4.2 and Ah = (Z/2)(Sa/g)/(R/I). Peak modal responses are combined by CQC with 5 % damping (Cl. 7.7.5.4).
- Base shear is scaled up to the static VB̄ = Ah(Ta)·W when lower (Cl. 7.7.3). Storey drift is checked against 0.004 (Cl. 7.11.1).
- The seismic design envelope covers 1.5(DL+LL), 1.2(DL+LL±EL), 1.5(DL±EL) and 0.9DL±1.5EL with EL in X and Y separately. The 100 % + 30 % orthogonal rule is not applied. The envelope feeds the "design critical beam" button.
- Verified on a single-mass column against the hand calculation (T = 2π√(m/k), VB = Ah·W), on the scaling rule, and against the code spectrum values.

## Detail drawing (UCS-based, DXF)

- Every view has its own **named UCS**: `ELEVATION` (origin at the soffit, outer face of the left support), `SECTION_A-A` (origin at the bottom-left corner of the section), and `NOTES`.
- Geometry is at true size in mm; the UCS maps each view into world coordinates.
- **DXF R12 export** has layers S-CONC, S-REBAR, S-STIRRUP, S-HATCH (45° diagonal hatching), S-DIM, S-TEXT and S-CENTER. Bars are drawn as donuts, φ is written as `%%c`, and the named UCS table is included. In AutoCAD, use **UCS ▸ Named ▸ SECTION_A-A ▸ Set Current**.
- Cantilevers automatically put the main steel at the top.

## SP 34 detailing (core/rcc/Sp34)
One rule set used by the main-space 3D, the 2D detail drawings, the BBS and the PDF reports (SP 34:1987 with IS 456:2000 and IS 13920:2016):
- **Beam–column joints:** beam bars stop at the column faces; continuous through interior joints; at exterior joints bent 90° at the far face inside the column bars, anchorage Ld + 10φ − 8φ from the inner face (IS 13920 Fig. 2). Joint type per beam end comes from connectivity (`ModelScenes.beamJoints`).
- **Curtailment (SP 34 Fig. 8.15):** ≥ ½ bottom bars into both supports, the rest stopped 0.1 l (end) / 0.15 l (interior) from the face; two top hangers through; extra top bars to 0.15 l and 0.25 l (≥ Ld) from the face.
- **Links / hoops:** first link 50 mm from the face, 2d hinge zones at min(d/4, 8φ, 100), d/2 elsewhere; column confinement over lo = max(D, lc/6, 450) at min(Dmin/4, 6φ, 100), continued through the joint; 135° hooks with max(10φ, 75) extension.
- **Laps:** columns only in the middle half (cranked 1:6, hoops ≤ 150 over the lap); beams not in joints, within 2d or at hinges. Column starters sit on the footing mat with a 90° leg; roof column bars are bent 90° into the beam by 12φ.
- **Slabs (3D):** bottom bars both ways into the beams to the centre line; top bars over continuous edges to 0.3·lx, over discontinuous edges half the span steel to 0.1·lx (SP 34 Sec. 9, Annex D-1.7). **Footings:** mesh legs turned up to the top cover.
- **One window:** in the main space every detail drawing opens over the 3D (PDF, DXF, Fit, ▴ expand, ✕) — member inspector → Drawing tab, node inspector → Footing detail, slab inspector → Detail drawing.
- Simply supported standalone beams keep IS 456 stirrup spacing (no hinge zones); continuous / frame beams use IS 13920 zones.

## Steel detailing (core/steel/SteelDetailing — IS 800:2007, SP 6(1))
- Bolts: d0 = d + 2 (M16–M24), pitch 3d (≥ 2.5d, ≤ min(32t, 300)), edge 1.7 d0 sheared / 1.5 d0 rolled (≤ 12tε), SP 6(1) back marks for angle legs; bearing-type bolt values per Cl. 10.3.3–10.3.5.
- Beam ends: double web cleats ISA 75×75×8 (D ≤ 300) or ISA 90×90×10, bolts M16 4.6 → M20 4.6 → M20 8.8 → M24 8.8 until the cleat fits the clear web.
- Column bases: slab base plate (bearing 0.6 fck incl. base moment, Cl. 7.4.3.1 thickness ≥ tf), ≥ 4 HD bolts, tension from the moment, embedment ≥ max(450, Ld, 20d), 40 mm non-shrink grout.
- Main space: rolled profiles, cleats, bolts and base plates in Solid view; steel inspector → connections, Cleat / Base plate detail (DXF, PDF). Note: SP 16 is the IS 456 design-aids handbook (RCC); steel follows IS 800 and SP 6.

## Lintel + sunshade, godown arch roof, footings in 3D
- **Sunshade (chajja)** on a lintel: member inspector → Role ▾ / Sunshade ▾ (450–1200 mm) or Edit → Sunshade on lintels ▾. Design per metre (core/rcc/Sunshade): root ≥ p/7 + cover (≥ 100), tip 75 mm, top steel anchored Ld into the lintel, 0.12 % distribution; the lintel gets the sunshade load and the torsion checks of IS 456 Cl. 41.
- **Godown** (⋯ → New godown): span 9–24 m, bays, eaves height, arch rise span/4–span/8, tie rods on/off, walls on plinth beams. The arch roof rests on RCC gutter channels over the eave beams; eave beams carry the sheet DL, curved-roof live load (IS 875-2), water in the gutter and, without ties, the thrust H = wL²/8h. Check the sheet itself in Roof ▸ Arch roof. "Add self-supporting arch roof over this model" puts the same roof on the top beams of any frame.
- **Footings in Solid view** sit at the founding depth (node inspector → Founding depth ▾, default 1.5 m) on a PCC bed, with a column pedestal up to the support node.

## Maintaining

- To add a new code table, put it in `core/codes/` with the clause in its KDoc.
- For every new design routine, add a test in `core/src/test/` whose expected values come from an independent hand calculation (see `tools/verify_beam.py`).
- UI screens only call `:core`. Keep formulas out of the `app` module.
