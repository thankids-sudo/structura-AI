# Structura AI: build roadmap

Each step is built, tested and committed separately.

## Phase 1: RCC Design (IS 456)
- [x] 1.0 Project scaffold: `:core` engine + `:app` Compose UI, home with all 4 modules
- [x] 1.1 Rectangular beam: singly/doubly, shear, deflection, detailing checks, shareable report
- [x] 1.1a UCS-based beam detail drawing (elevation + section A-A) with DXF R12 export
- [x] 1.2 Two-layer bars with automatic d recalculation; flanged (T/L) beams per Cl. 23.1.2 & Annex G-2
- [x] 1.3 Slabs: one-way, cantilever, two-way simply supported (Table 27)
- [x] 1.3b Two-way restrained slabs (Table 26, 9 edge cases, top steel, corner torsion D-1.8 – D-1.10, BBS)
- [x] 1.4 Columns: axial + uniaxial/biaxial (Cl. 39, SP 16 interaction charts), slenderness (Cl. 25)
- [x] 1.5 Isolated footings: bearing, one-way & punching shear, flexure (Cl. 34)
- [x] 1.5b Footings with uniaxial / biaxial moment: kern check, trapezoidal pressure for flexure and shear
- [x] Branding: launcher icon (adaptive + legacy), Play Store 512 px icon, logo on Home
- [x] 1.6 Loads: IS 875 Part 1/2 unit weights, imposed loads, wall/slab loads, partition allowance, LL reduction (Cl. 3.2.1), Table 18
- [x] 1.7 Bar bending schedule export (CSV / Excel)

## Phase 2: Steel Design (IS 800:2007)
- [x] 2.1 Section library: ISMB / ISHB / ISMC / SHS / RHS / CHS / custom I (computed from IS 808 nominal dimensions)
- [x] 2.1b Section table import (CSV from SP 6(1) / IS 808: ISLB, ISWB, ISJB, channels, tubes; tabulated A, I, Z override geometry). Angles: import rejected until angle design (Cl. 7.5) is added
- [x] 2.2 Laterally supported / unsupported beams (Cl. 8.2), shear (Cl. 8.4), deflection (Table 6)
- [x] 2.3 Compression members (Cl. 7.1, buckling curves a–d); beam-columns (Cl. 9.3)
- [x] 2.4 Tension members (Cl. 6); bolted & welded connections (Cl. 10)
- [x] 2.5 Steel member checks straight from 3D Studio results (SteelModelCheck: all ULS combos, η colouring, report + JSON)

## Phase 3: Frame Analysis + AI
- [x] 3.1 3D frame FEM (6 DOF/node): continuous beam, portal frame and space frame templates, N/V/M diagrams, deformed shape
- [x] 3.2 Equilibrium check, mechanism detection, CSV export
- [x] 3.3 Critical beam from FEM handed to the IS 456 beam designer
- [x] 3.3a Member end hinges, point loads on members, DL/LL/WL load cases, IS 456 Table 18 combinations, ULS envelope
- [x] 3.3c Interactive live loads with animated 3D deformation
- [x] 3.3b 3D Studio: node/member editor with work planes, snap, split, supports, loads, undo/redo, project save/open, HTML report
- [x] 3.3d Global elastic buckling λcr with mode shape
- [x] 3.3e Modal analysis (frequencies, mode shapes, mass participation)
- [x] 3.3e2 IS 1893 response spectrum (CQC), base-shear scaling, drift check, seismic design envelope
- [x] 3.3f Timoshenko beams, hollow-section catalogue (steel + GFRP), rotational end springs
- [x] 3.3f2 Rigid end offsets, partial / trapezoidal member loads
- [x] 3.3g Q4 flat-shell panels (slabs / walls) with panel mesh and pressure loads
- [x] 3.3h Indian Standards reference + load assumptions calculators
- [x] 3.3i STAAD-style floor load transfer to beams, Engineering JSON export, STAAD.Pro .std export
- [x] 3.4 AI result check: load path, equilibrium, uplift, hanging columns, beam axial, idle members, deflection span/250, drift 0.004h, near-mechanism, proportions, missing cases/combinations — with clauses

## Phase 4: Drawing → Structure AI
- [x] 4.1 Import a DXF plan and detect the grid (LINE, LWPOLYLINE, POLYLINE, CIRCLE, blocks; $INSUNITS)
- [x] 4.1b PDF / photo of a plan: on-device vision (adaptive threshold, morphology, blob detection), scale from one span
- [x] 4.2 Propose a column and beam layout for the user to edit (tap to remove columns; beams re-proposed)
- [x] 4.3 Load take-down and preliminary sizing of every member (slab lx/32, beam span/12, columns Cl. 39.3)
- [x] 4.4 Export the design summary and quantities (CSV); 3D model straight into Studio
- [x] 4.4b Hand-over to EstimateX / JAUEstimate: BOQ .xlsx (Measurement + Abstract with live formulas, bordered) and JSON (schema structura-ai/boq-v1) with the user's SOR codes and rates

## Phase 5 — STAAD workflow parity (CEE 330L)
- [x] 5.1 Truss / tension-only members, roller & spring supports, 2D plane mode, point moments
- [x] 5.2 Six-component STATIC CHECK
- [x] 5.3 Parametric sections (T, I, channel, circle, triangle, angle) with Iω; ISA / JIS angles; ACI Ec
- [x] 5.4 Translational repeat, Fink and Pratt truss generators
- [x] 5.5 IS 1893 equivalent static and IS 875-3 wind load generators
- [x] 5.6 CEE 330L benchmark suite B1–B4 (CI) + Studio templates
- [x] 5.7 Inclined supports (support axes rotated, reactions reported globally)
- [x] 5.8 Non-uniform (Vlasov) warping torsion: warping restrained/free per member end, exact torsional stiffness, bimoment / St Venant / warping torque output
- [x] 5.9 Imperial ↔ SI unit converter (Loads screen); benchmarks convert at the boundary
- [x] 5.10 IS 800 single-angle members: tension Cl. 6.2 / 6.3.3 (α·An·fu/γm1), compression Cl. 7.5.1.2 (λe, Table 12), Table 2 classification; angles in Studio steel checks; Steel screen "Single angle"
- [x] 5.11 IS 1893 accidental eccentricity ±5 % (Cl. 7.8.2) and EX / EY cases with 100 % + 30 % combinations (Cl. 6.3.4.1, 25 combinations)
- [x] 5.12 Warping continuity across joints: 7th (warping) DOF at nodes where member ends are marked "continuous", exact Vlasov [φ, θ] member matrix (split cantilever = single-member closed form to 1e-15)
- [x] 5.13 Imperial input in the Studio editors (ft, kip, kip/ft, psf; node inspector in in / kip / kip·ft), stored in SI
- [x] 5.14 Block shear for angles, IS 800 Cl. 6.4.1 (one bolt line)

## Phase 6 — Projects, roofs, walls, PDF
- [x] 6.1 Project start screen: new / open / continue / delete; autosave of model and design inputs
- [x] 6.2 Roof truss analysis and design (Fink, Pratt, Howe, Fan; angles; purlins)
- [x] 6.3 Self-supported corrugated arch roof with custom profile
- [x] 6.4 Walls: masonry (IS 1905), RCC (IS 456 Cl. 32), compound wall
- [x] 6.5 Cantilever retaining wall
- [x] 6.6 PDF reports (design modules and frame analysis)
- [x] 6.7 Counterfort retaining wall (continuous stem/heel slabs, T-beam counterfort, ties); double-angle truss members (IS 800 Cl. 7.5.2, tack spacing Cl. 7.8.1); gusset / bolt joint sketches in the PDF and a DXF detail drawing
- [x] 6.8 Gusset Whitmore yield and block shear (IS 800 Cl. 6.2, 6.4.1); welded truss connections (Cl. 10.5.7); counterfort weight net of displaced fill
- [x] 6.9 Workbench viewport: build-in and idle-spin animation, animated deflected shape after Analyse, view / combination chips, load-case filter, one-finger rotate, two-finger pan + zoom, double-tap fit
- [x] 6.10 Animated 3D scene in every design module (core/viz Scene3D, WallScenes, RoofScenes; app SceneView): staged construction build-up, reinforcement, earth / base pressure, loads, dimensions; X-ray, layer toggles, section / plan views, full screen
- [x] 6.11 Workbench: live auto-analysis with the animated deflected shape; Draw mode in the main space (Select, Node, Member, ½ Split, Fix, Pin, Load, UDL, Delete, undo / redo, work plane XY / XZ / YZ, snap 0.5–3 m)
- [x] 6.12 Main-space editing of selections (core/fem/ModelOps): multi-select with filters (all, none, invert, columns, beams, braces, supports, same level, similar); move, copy (translational repeat), mirror, rotate (polar repeat), delete, section, releases, supports, loads, divide; whole-model design (core/fem/RccModelDesign: IS 456 beams and columns from the envelope + IS 800 steel) coloured in the main space with a member list and hand-off to the beam designer; "Add to project" for designed trusses and arches
- [x] 6.13 Black-and-white main space with Model / Edit / Loads / Analyse / Design modes, member & node inspector (properties, envelope forces, clause-wise design), validation list (core/fem/Validation); IS 456 beams designed for sagging and hogging with the support condition from connectivity, development length (Cl. 26.2.1), torsion, side-face steel, IS 13920 proportions; column p < 0.8 % now fails (Cl. 26.5.3.1(a))
- [x] 6.14 Whole-structure solid 3D in the main space (core/viz/ModelScenes: footings → columns → beams → slabs → reinforcement from the design → loads → dimensions) and a 3D tab per member; node / member / section annotations, grid dimension chains, UCS icon and UCS-at-node work plane; member roles (plinth beam, ground / tie beam with the IS 1893-1 Cl. 7.12.1 tie force, lintel with the 60° masonry triangle) and wall loads; footings per support (core/rcc/FoundationDesign: isolated pad, sloped, stepped, combined two-column); circular columns by strain compatibility (core/rcc/CircularColumn); STAAD .std import (core/fem/StaadImport) and .json import; one-tap full project report (core/fem/ProjectReport)
- [x] 6.15 Editable dimensions in the main space (tap a grid dimension → bay / storey changes, stretch beyond or before; member length; node coordinates — core/fem/ModelOps.setSpan / setMemberLength)
- [x] 6.16 LaserPlan integration (core/plan/LaserPlanImport): .laserplan.json survey → RCC frame (columns at main-wall corners and on long walls, beams per floor, plinth beams, wall loads less openings, slab loads by the IS 456 Cl. 24.5 45° rule, pad footings) and a CAD layer (room outlines, wall lengths, opening tags, LaserPlan CAD entities; DXF drawings too) drawn under the frame with object snap for tracing
- [x] 6.17 Column and footing detail drawings (core/drawing/ColumnDetailer, FootingDetailer) with DXF; PDF reports with calculation, checks, drawings and BBS for beam / column / footing (core/rcc/MemberReports, report/DrawingFigure); detail-drawing screen for all three and from main-space members; colour results in Analyse / Design
- [x] 6.18 Slabs in the main space (core/fem/SlabSystem: rectangular beam bays, IS 456 Cl. 24.5 loads to beams, Annex D design with edge continuity from neighbouring slabs, least-thickness suggestion); slab detail drawing (core/drawing/SlabDetailer) and PDF; slab schedule in the project report; colour legend moved below the caption

- [x] 6.19 SP 34 detailing in every member (core/rcc/Sp34 — one rule set for 3D, drawings, BBS and reports): beam bars stop at the column faces, run continuous through interior joints and are anchored at exterior joints with a 90° bend at the far face inside the column bars, anchorage Ld + 10φ − 8φ (IS 13920 Fig. 2); SP 34 Fig. 8.15 curtailment (≥ ½ bottom bars into supports, rest at 0.1 l / 0.15 l; two top hangers through, extra top bars to 0.15 l / 0.25 l; Cl. 26.2.3.3–26.2.3.4); links first at 50 mm with 2d hinge zones at min(d/4, 8φ, 100) (IS 13920 Cl. 6.3.5); column hoops with lo = max(D, lc/6, 450) confinement at min(Dmin/4, 6φ, 100) continued through the joint, laps only in the middle half cranked 1:6, starters with 90° legs on the footing mat, 90° bends into the roof beam; 135° hooks max(10φ, 75); SP 34 notes on beam / column / footing / slab drawings; beam BBS split into continuing / curtailed / extra-top bars and zoned links; column BBS with lo and joint hoops
- [x] 6.20 SP 34 for every element in the main-space 3D: slab bars (bottom both ways into the beams to the centre line; top bars over continuous edges to 0.3·lx, over discontinuous edges 50 % of span steel to 0.1·lx — SP 34 Sec. 9, IS 456 Annex D-1.7), footing mesh legs turned up (SP 34), with beams, columns, joints from 6.19. One-window main space: detail drawings (beam, column, footing, slab) open over the 3D space with PDF / DXF / fit / expand — no screen change; member inspector "Drawing" tab; expandable inspector (▴/▾); workflow ticks on the mode tabs (Model ✓ Loads ✓ Analyse ✓ Design ✓); "Solid" view button
- [x] 6.21 Steel detailing to IS 800:2007 with SP 6(1) gauges / back marks (core/steel/SteelDetailing): bolt rules (d0, 3d pitch ≥ 2.5d, ≤ min(32t, 300), edge 1.7 d0 / 1.5 d0, ≤ 12tε); beam-end double web cleats (ISA 75 / 90, bolts double shear through the web and single shear to the column / girder, cleat length ≤ clear web, cleat shear yielding); slab base plates (0.6 fck bearing with the base moment, ts = √(2.5w(a² − 0.3b²)γm0/fy) ≥ tf, ≥ 4 HD bolts sized for the moment tension, embedment, grout); rolled I / channel profiles, cleats, bolts, base plates and HD bolts in the main-space 3D; connection drawings (core/drawing/SteelDetailer) with DXF and PDF reports; connections in the steel member inspector and the Drawing tab. (SP 16 is the RCC design-aids handbook for IS 456 — steel detailing follows IS 800 and SP 6.)
- [x] 6.22 Footings in the solid view founded at the set depth below the support (FootingSpec.depthBelow, default 1.5 m) with a 100 mm PCC bed and a column pedestal up to the support, long side along the column depth; founding depth / SBC / type as drop-downs. Lintel + sunshade (chajja) (core/rcc/Sunshade: tapered cantilever slab, l/d ≤ 7, top steel anchored Ld into the lintel, IS 875-2 loads; lintel UDL and torsion checks Cl. 41.3 / 41.4; 3D, drawing core/drawing/SunshadeDetailer, PDF). Godown / shed (core/fem/Godown): RCC columns, gutter beams with an RCC gutter channel, gable ties, plinth beams with walls, isolated footings, self-supporting arch roof resting on the gutters (ArchSpec; IS 875-2 curved-roof live load, two-hinged thrust wL²/8h or tie rods; water in gutters); "add arch roof over this model". UI: drop-downs for view, show, select, operations, plane, snap, load type / case, result / combination, role, sunshade, support, footing
- [x] 6.23 Godown completion: the corrugated arch sheet is checked in the main-space design run (IS 801 / IS 800 arch FEM with buckling, Design ▸ "Arch sheet η … λcr …" → PDF); wind uplift on the sheet goes to the gutter beams as WL (IS 875-3, Cpe thirds −0.6/−0.8/−0.5, Cpi +0.2) so wind combinations are designed; RCC eave gutter (core/rcc/Gutter: upstands for water to the brim, 0.24 % steel IS 3370-2, beam width ≥ w + 2t, Manning capacity at 1:200 vs rainfall on the half roof, number of outlets, RWP flow) with section drawing and PDF; gable walls under the arch with a rolling-shutter opening in the 3D
- [x] 6.24 Godown gables: RCC wind posts (230 × 300 at ≤ 3.5 m, fixed base, tied to the split gable beam) with gable wind as WL (IS 875-3: windward 0.8 + 0.2, leeward 0.5 + 0.2 on the post tributary width); 230 brick gable panel check M = ps²/12 vs 0.14 MPa (IS 1905 Cl. 5.4.2) and RCC band over the arch. Combined project report now includes lintel sunshades, arch roof (per-eave loads, sheet result), gutter design, gable checks, steel connections and the SP 34 / IS 13920 detailing rules applied
- [x] 6.25 Project report with all member drawings and SP 34 junction details: members of the same size and steel grouped into types (B1…, C1…, F1…) and drawn once with the member / node list (core/fem/MemberDrawings); five junction details drawn with the governing beam and column of the project (core/drawing/JunctionDetailer: exterior joint with Ld + 10φ − 8φ anchorage, interior joint with 0.15 l / 0.25 l top bars, roof joint with 12φ column-bar bends, column splice in the middle half cranked 1:6 with lo confinement, footing–column junction with starters and pedestal); sunshade, gutter and steel connection drawings in the report; Design ▸ Junction details ▾ opens each detail in place
- [x] 6.26 True drawings for every foundation type and circular columns: core/drawing/FoundationDetailer (pad / sloped with edge depth and slope lines / stepped with the upper step / combined with both columns, c/c, top bars between the columns; founding depth, PCC, starters with 90° legs, notes with the design steps and checks) and core/drawing/CircularColumnDetailer (section with bars on the circle and circular hoops, elevation with lo zones, lap in the middle half cranked 1:6); used in the main space (node / member inspectors) and in the project report
- [x] 6.27 Lateral loads in the main space: Loads ▸ Lateral ▾ → IS 1893 static EX + EY (zone, soil, I, R, accidental eccentricity as drop-downs; 100 % + 30 % combinations) and IS 875-3 storey wind along X (case WL) or Y (new case WY), each reversed ± in the combinations; new case WU for roof uplift that acts with every wind combination and is never reversed (arch roof). Godown: across-span wind on the long-wall columns (Cpe +0.7 / −0.25 with Cpi ∓0.2, case WL), gable wind on the posts (case WY), uplift WU; wind posts rotated β = 90° so the 300 side resists the gable wind. Member inspector ▸ Section β ▾ to rotate any section 90°. Small pads whose bars cannot develop Ld even with a 90° bend are enlarged in 100 mm steps until anchorage passes (IS 456 Cl. 26.2.1, 34.2.4.3)
- [x] 6.28 Main-space interaction: interactive UCS / view cube (app/ui/fem/ViewCube) — tap a face for the plan or an elevation, near an edge or corner for that edge / corner view, drag to orbit, double-tap for the isometric; smooth camera turn; X / Y / Z axes and a ground compass on the cube; current view named under it; in Edit mode the work plane follows the chosen face. Select tools: Pick ▾ Tap / Box (drag → window = fully inside, drag ← crossing = touching, AutoCAD convention, solid vs dashed outline) / Lasso; Drag ▾ adds or removes; two fingers still pan and zoom
- [x] 6.29 Element palette in Edit (Element ▾ + pop-up for dimensions / properties): simply supported beam (ends released), continuous beam (chain), cantilever beam, T-beam (flange bf = l0/6 + bw + 6Df from the slab, Cl. 23.1.2), lintel (+ sunshade), plinth beam, ground / tie beam, rectangular / circular column (height, footing type and SBC at a ground base), footing (type, SBC, founding depth), slab (tap inside a bay: thickness, LL, FF, grade), sunshade on a lintel, cantilever and counterfort retaining walls (two taps, earth on the left; H, φ, γ, q, SBC, spacing — designed by the Walls modules, 3D with base, stem, counterforts and retained earth, PDF from Design ▸ Retaining walls ▾, in the project report), steel beam / column / brace from the section library. New roles CANTILEVER / SIMPLE_BEAM / CONTINUOUS_BEAM / T_BEAM set the IS 456 support condition; plan-view elements switch the camera to TOP and the work plane to XY
- [x] 6.30 Staircase element (core/rcc/Staircase, IS 456 Cl. 33): straight or dog-legged, floor height, width, riser / tread (NBC Part 4 check), imposed 3 / 4 / 5 kN/m²; effective span going + landing, loads on plan (waist /cos θ, steps R/2), Mu = wL²/8, waist from slim start until deflection (20·kt) and shear pass, distribution, reactions; 3D steps and landing; longitudinal section drawing (core/drawing/StairDetailer) with SP 34 kink detailing. Retaining wall drawings (core/drawing/RetainingWallDetailer): section with toe / stem / heel bars, L-anchorage, curtailment at mid-height, distribution, weep holes and filter; counterfort plan. Design ▸ Retaining walls ▾ / Staircases ▾ open the drawings in place; both in the project report with drawings
- [x] 6.31 Staircase loads to the frame (core/fem/StairLoads): the reaction of each flight (characteristic DL and LL × flight width) goes as UDLs to the beam lying on its support line — foot, landing / head — at the right level; supports without a beam are flagged on placement and in the report
- [x] 6.32 View cube drives the Solid view too (shared OrbitCam interface; the solid view's auto-spin stops when the cube owns the camera; ⤢ fits both). Member inspector ▸ "✎ Edit size, grade, role, releases" pop-up for any existing member: b × D or diameter, concrete grade or steel section from the library, role, section β, end releases (rigid / start / end / both pinned)
- [x] 6.33 Convenience: long-press anywhere in the main space for a context menu (member: edit, inspect, detail drawing, select / select similar, add UDL, split, delete; node: inspect, support type, footing drawing, select, delete; slab: inspect; empty space: fit, plan, front, place element, find); "Next step ▸" guide button (place an element → add loads → analyse → design → fix failures → report); undo ↶ / redo ↷ always in the top bar; Find (⋯ or long-press): M12 / N5 opens the inspector, text such as ISMB 300, 300x450 or Lintel selects all matching members
