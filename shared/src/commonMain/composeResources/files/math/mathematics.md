# The mathematics of the Mandelbrot set

## 1. The object in the picture

A complex number is a point in the plane: a + bi, where i is the square root of
−1, written with a real part a and an imaginary part b. Adding complex numbers
adds componentwise, and multiplying uses i² = −1:

(a + bi)(c + di) = (ac − bd) + (ad + bc)i

The app draws the orbit of one such number under one rule, applied over and over:

z → z² + c

The sequence z₀ = 0, z₁ = z₀² + c, z₂ = z₁² + c, … is called the orbit of c. The
Mandelbrot set M is the set of all c for which this orbit stays bounded — it
never wanders beyond some fixed distance from the origin. The black region of
the picture is exactly M; every pixel stands for one value of c.

Starting at z₀ = 0 is not an arbitrary convention. Zero is the critical point of
the map z² + c (the point where the derivative 2z vanishes), and Fatou and Julia
showed a century ago that the fate of the critical orbit decides the character of the whole dynamics [(Fatou, 1919–1920; Julia, 1918)](#fatou). Their classification concerns Julia sets and holds for every rational map, not just z² + c; the Mandelbrot set is a later object — not the dynamics of one map, but a catalogue of the maps, one point per parameter.

![Figure 1. The Mandelbrot set at the app's home view: centre −0.6 + 0i, span 3.2, the Ember palette at colour density 32, 256 iterations — rendered with the same arithmetic the app uses. Everything that follows is about what the black region is and where the colours come from.](math/img/overview.png)

### What an orbit actually looks like

An orbit is a *sequence*, and that is the part a still picture cannot show: a
figure of an orbit is a figure of its trace, with the motion left to the reader
to imagine. So here it is moving. Pick a parameter and step through the
iteration; the dashed circle is |z| = 2, the boundary derived in section 3, and
the red dot is c itself.

![Figure 2. The orbit of c under z → z² + c, computed a step at a time. The three parameters show the three things an orbit can do: stay wandering in a bounded region, fall into a repeating cycle, or cross |z| = 2 and leave for good. Every pixel of the picture is one of these sequences, and the black region is exactly the parameters whose sequence never leaves.](animation:orbit)

Three things are worth noticing. The orbit that stays bounded does not settle
down — it wanders forever inside a small region, and no finite number of steps
proves it will not leave, which is why the app spends a fixed budget and calls
whatever is left "interior". The orbit that cycles reaches a point it has
visited before, and from then on it can only repeat. And the orbit that escapes
does so decisively: once past 2 each step is farther out than the last, and it
is gone.

## 2. A short history

The mathematics is older than the picture by sixty years. Pierre Fatou and
Gaston Julia created the theory of iterated complex maps in the late 1910s,
working by pure reasoning, pen on paper, with no computer to draw anything [(Julia, 1918; Fatou, 1919–1920)](#julia). Julia, badly wounded in the First World War in 1915, wrote much of his 300-page memoir *Mémoire sur l’itération des fonctions rationnelles* during his recovery; it won the 1918 Grand Prix of the Paris
Academy of Sciences. Their theory classified the possible shapes of iteration
but produced no images — drawing one would have meant months of hand
computation, executed one point at a time.

![Pierre Fatou (1878–1929), who set out the theory of iterated complex maps in the memoirs of 1919–1920. Photographer unknown; public domain, via Wikimedia Commons.](portrait:math/img/people/fatou.jpg)

![Gaston Julia (1893–1978), photographed with Gustav Herglotz. Julia's 300-page memoir of 1918 covered the same ground independently and won the Academy's Grand Prix. Photograph by Konrad Jacobs, Erlangen; CC BY-SA 2.0 DE, via Wikimedia Commons.](portrait:math/img/people/julia.jpg)

The first picture came in 1978, from Robert Brooks and Peter Matelski, who
needed the set only as an illustration inside a paper about something else (Kleinian groups) [(Brooks & Matelski, 1981)](#brooks-matelski). Independently, Benoit Mandelbrot, then at IBM's Thomas J.
Watson Research Center, visualised the set there on 1 March 1980, using the
newly available computer graphics of the research labs, and studied it as an example of the "fractals" he had named in 1975 [(Mandelbrot, 1980, 1982)](#mandelbrot-1980) — the family he was plotting was z → λz(1 − z), which is z² + c in disguise, a linear change of variables apart, and the word "fractal" dates from his 1975 essay *Les objets fractals*, which the English [*The Fractal Geometry of Nature* (1982)](#mandelbrot-1982) made universal. The early printouts were
crude: line-printer characters, and later low-resolution plots that famously
hid the satellite islands — the coarse hardware of the time was suspected
rather than the mathematics, and Mandelbrot's point was precisely that the
object out-drew any machine drawing it.

![Benoît Mandelbrot (1924–2010), who visualised the set at IBM in 1980 and gave "fractal" its name. Photograph by Rama; CC BY-SA 2.0 FR, via Wikimedia Commons.](portrait:math/img/people/mandelbrot.jpg)

The name "Mandelbrot set" was actually coined by Adrien Douady and John Hubbard,
who in 1982 began the real mathematical study of the object: they proved M is
compact and connected, showed that its complement can be uniformised by a single
holomorphic function, and connected it to the Julia sets it parameterises [(Douady & Hubbard, 1982, 1984/85)](#douady-hubbard).
They named it in honour of Mandelbrot's role in making the scientific world look
at it at all.

![Adrien Douady (1935–2006), photographed in 1968. With Hubbard he named the set and began its mathematical study. Photograph by George Bergman; CC BY-SA 4.0, via Wikimedia Commons.](portrait:math/img/people/douady.jpg)

![John H. Hubbard, photographed in 2011. Douady and Hubbard proved the set compact and connected and tied it to the Julia sets it parameterises. Photograph © Mathematisches Forschungsinstitut Oberwolfach; CC BY-SA 2.0 DE, via Wikimedia Commons.](portrait:math/img/people/hubbard.jpg)

Public fame came in the mid-1980s. Heinz-Otto Peitgen and Peter Richter's book
*The Beauty of Fractals* (1986) filled glossy pages with high-resolution renderings [(Peitgen & Richter, 1986)](#peitgen-richter) — the book also toured as the Goethe-Institut’s 1985 exhibition "Frontiers of Chaos" — and A. K. Dewdney’s "Computer Recreations" column in Scientific American (August 1985) handed hobbyists the algorithm, printed in BASIC [(Dewdney, 1985)](#dewdney); the column’s cover art came from the Peitgen–Richter–Saupe group at the University of Bremen. The set became the first mathematical object discovered by many
people on the machines that drew it.

![Heinz-Otto Peitgen (1945–2017), whose *The Beauty of Fractals* put high-resolution renderings in front of a general audience. Photograph by Peter Rigaud; CC BY-SA 3.0 DE, via Wikimedia Commons.](portrait:math/img/people/peitgen.jpg)

The mathematics has not stood still. Tan Lei proved in 1990 that at certain
boundary points, zooming into M shows, asymptotically, the Julia set of that very parameter [(Tan Lei, 1990)](#tan-lei) — stated precisely at Misiurewicz parameters, those whose critical orbit is eventually periodic, and surviving at the rest as a rule of thumb — the deep-zoom spirals you see in the app are, in a precise
sense, pictures of Julia sets. Shishikura proved in 1998 that the boundary of M,
a curve, has Hausdorff dimension 2: as wiggly as a two-dimensional object can be — its boundary contains no smooth curve segments at any scale, all wrinkles [(Shishikura, 1998)](#shishikura). And the deepest structural question — whether M is *locally connected*,
the MLC conjecture, which would settle the shape of the set once and for all —
remains open, though [Yoccoz (1994)](#yoccoz) proved it at every non-renormalizable parameter. Numerically, the area of the set is estimated at about 1.5066 by
exhaustive pixel enumeration, but no closed form is known [(Ewing & Schober, 1992)](#ewing-schober) — their analytic series yields upper bounds on the area but converges far too slowly for a sharp value.

![Tan Lei (1963–2016), who proved the asymptotic similarity between the set and the Julia sets of its boundary points. Photograph by Renate Schmid © Mathematisches Forschungsinstitut Oberwolfach; CC BY-SA 2.0 DE, via Wikimedia Commons.](portrait:math/img/people/tanlei.jpg)

![Mitsuhiro Shishikura, who proved in 1998 that the boundary has Hausdorff dimension 2. Photograph by Renate Schmid © Mathematisches Forschungsinstitut Oberwolfach; CC BY-SA 2.0 DE, via Wikimedia Commons.](portrait:math/img/people/shishikura.jpg)

![Jean-Christophe Yoccoz (1957–2016), Fields Medallist, who proved local connectivity at a large explicit class of parameters. Photograph by Renate Schmid © Mathematisches Forschungsinstitut Oberwolfach; CC BY-SA 2.0 DE, via Wikimedia Commons.](portrait:math/img/people/yoccoz.jpg)

## 3. The escape rule, derived

Why is there a simple test at all for "the orbit runs away"? Because squaring a
big number dominates everything added to it. The triangle inequality gives

|z² + c| ≥ |z|² − |c|

and from this one line the whole criterion follows.

First, no c with |c| > 2 can be in the set: the orbit starts at z₁ = c, so
|z₁| = |c| > 2, and the bound above gives |z₂| ≥ |c|² − |c| = |c|(|c| − 1) > |c|
— the orbit is already growing. Second, fix any c with |c| ≤ 2. The moment some
zₙ satisfies |zₙ| > 2, then automatically |zₙ| > |c| as well, and the same
computation applies: |zₙ₊₁| ≥ |zₙ|(|zₙ| − 1) > |zₙ|, each step strictly
increases the modulus, and since each step at least multiplies by (|zₙ| − 1) > 1
while |zₙ| itself keeps growing, the orbit diverges to infinity. So:

- The whole set lies inside the closed disc of radius 2.
- For any c, if the orbit ever passes |z| = 2, that pixel is outside M — no
  matter what happens later, it can never come back.

That is the mathematical stopping rule. The app runs the iteration a fixed
budget of steps; a pixel that has not escaped by then is coloured as interior.

### The interior shortcuts

Most black pixels of the home view are not found by iterating at all — they are
found by algebra. The main body of the set is a cardioid, and the disc next to
it is the period-2 bulb. A parameter c = x + yi is in the bulb exactly when
(x + 1)² + y² < 1/16 (a disc of radius 1/4 centred at −1), and in the cardioid
exactly when

q(q + x − 1/4) < y²/4, where q = (x − 1/4)² + y²

The cardioid test comes from the parametrisation c = e^(iθ)/2 − e^(2iθ)/4 by
eliminating θ; the derivation is given in [Peitgen and Saupe (1988)](#peitgen-saupe). Pixels inside
these two regions never escape, and paying the full iteration budget for each of
them would be the single most expensive thing in the whole render, so the app tests them first: the two regions are the overwhelming majority of the set’s area, and at the home view most pixels are interior, each of which would otherwise cost the full budget of iterations.

![Figure 3. The two interior tests drawn over the set: the main cardioid (the curve c = e^(iθ)/2 − e^(2iθ)/4) and the period-2 bulb (the disc of radius 1/4 centred on −1). Together they are most of the black.](math/img/cardioid.png)

## 4. How many iterations to spend

Escape is decided eventually, but pixels near the boundary take a long time —
the closer c is to M, the longer the orbit lingers. The app therefore scales the
budget with the magnification: a view needs about

N = 256 + 96 · (log₁₀ magnification)^1.35

iterations, between 64 and 500,000¹⁴. At the home view that is 256; at the
Deep dive landmark, magnification 9.3·10¹⁰⁰, it is about 48,000. The exponent
1.35 is empirical — tuned against how escape times actually grow along the boundary rather than derived; what is actually proven about the geometry near the boundary is surveyed in [(Yoccoz, 1994)](#yoccoz). The "Detail" slider multiplies the budget to trade time for finer filaments.

## 5. From counts to gradients: the smooth escape value

An integer escape count (this pixel escaped at n = 14, its neighbour at n = 13)
paints visible stair-steps: every pixel of a band gets exactly the same number,
and the bands jump. The fix is to compute a fractional escape value, and its
justification is potential theory.

![Figure 4. The same view of Seahorse Valley twice: on the left, the plain integer escape count as the palette position (colour density 8, to make the bands chunky); on the right, the smooth escape value. Every pixel of a stripe on the left is exactly one colour; on the right the stripes become the gradients the app shows.](math/img/bands.png)

During the escape phase the orbit obeys |zₙ₊₁| ≈ |zₙ|², because squaring
has taken over. Taking logarithms — logarithms of the modulus, because the
modulus itself grows like a tower of squarings:

log |zₙ| ≈ 2 · log |zₙ₋₁|

The worked example of section 6 shows the effect in numbers — the orbit wanders
for eight steps, and then the log of the modulus takes off along a line whose
slope doubles with every step:

![Figure 5. log₂ of the orbit's modulus against the iteration, for the worked example of section 6. The dotted line is |z| = 2: the point of no return. After it, the curve is nearly a straightening tower — each step multiplies log|zₙ| by two.](math/img/growth.png)

Douady and Hubbard showed that the limit G(c) = lim 2⁻ⁿ log |zₙ| exists
outside the set and is exactly the Green's function of M; its level curves are
the "equipotentials" that escape-time pictures really draw [(Douady & Hubbard, 1982)](#douady-hubbard).

![Figure 6. Escape-time bands around the boundary of the set, at Seahorse Valley (centre −0.75 + 0.1i, span 0.09): each band is one level curve of the potential — an equipotential, not an arbitrary stripe.](math/img/seahorse.png) To turn this
into a per-pixel number, ask: how far through a step was the orbit when it
crossed the escape radius R? If |zₙ| is just past R, the escape was "fresh",
and the fractional value should be close to n. If |zₙ| is far past R, the orbit
was most of a step ahead of schedule, and the value should be smaller. Solving
log |zₙ| = 2^(n−ν) · log R for ν gives the formula the app uses:

ν = n − log₂( log |zₙ| / log R )

Two properties make this the right quantity. It is *invariant under further
iteration*: replace n by n + 1 and log |z| doubles, so log₂ of it increases by
exactly 1 and ν is unchanged — the number does not depend on where you stopped
the loop. And it is *continuous across the plane*: neighbouring pixels whose
orbits escape nearly together get nearly equal values, which is why the colours
come out as flowing gradients. The app uses R = 10⁶ rather than the textbook 2,
because the normalisation above is exact only in the limit |z| → ∞ and at |z| = 2 it is visibly not. The generous radius costs about log₂(log 10⁶ / log 2) ≈ 4.3 extra iterations beyond |z| = 2 — the modulus squares every step by then, so the accuracy comes nearly free.

### What the renderer keeps of an orbit

This is the point at which the orbit disappears. The renderer computes a whole
sequence for a pixel — dozens of steps at the home view, tens of thousands at
depth — and then keeps **one number** from it: ν. The orbit itself is discarded
the moment the loop ends; nothing in the app stores a trajectory. A frame is an
array of these values, one per pixel, and that array is the entire memory of
every orbit that was computed to make it.

That is why colour is not part of rendering in this app. Palette, colour density
and colour shift act on the stored ν, so changing them repaints the frame
without re-running a single iteration — at depth, the difference between instant
and half a minute. It is also why the pictures are continuous: ν varies smoothly
between neighbouring pixels, so a palette applied to it produces bands that flow
rather than stripes that step.

The figure below is one horizontal line of the plane, crossing the boundary. The
strip at the top is what the renderer paints. The curve beneath it is ν for the
same pixels — the same numbers, drawn as a graph instead of as colour.

![Figure 7. A line of pixels crossing the boundary of the set, computed with the app's own kernel at its own escape radius. Above: the colours the renderer would paint. Below: the smooth escape value behind each one, rising steeply as the line approaches the set and undefined inside it. The marker walks the line so the two can be read against each other — the banding is not an effect applied to the mathematics, it is the mathematics, divided by the colour density and looked up on the palette.](animation:escape-to-colour)

## 6. From pixel to colour: a worked example

Here is one pixel, computed exactly as the app computes it, at the home view:
centre −0.6 + 0i, span 3.2 — the span is the extent of the shorter screen edge,
so a portrait and a landscape view frame the same region. On a 400 × 800
screen the distance between neighbouring pixel centres is 3.2 / 400 = 0.008.

### Step 1 — which complex number is under the pixel?

For pixel (72, 396), counting from the top-left corner, the app measures from
the centre of the pixel (the + 0.5 below) and flips the imaginary axis, since
screen y grows downward but the plane's imaginary axis points up:

Re(c) = −0.6 + (72 − 200 + 0.5) · 0.008 = −1.62

Im(c) = 0 − (396 − 400 + 0.5) · 0.008 = +0.028

So this pixel is the number c = −1.62 + 0.028i.

### Step 2 — iterate

Starting from z₀ = 0, the orbit is:

| n | zₙ | magnitude |
| --- | --- | --- |
| 1 | −1.6200 + 0.0280i | 1.6202 |
| 2 | 1.0036 − 0.0627i | 1.0056 |
| 3 | −0.6167 − 0.0979i | 0.6244 |
| 4 | −1.2493 + 0.1487i | 1.2581 |
| 5 | −0.0814 − 0.3436i | 0.3532 |
| 6 | −1.7315 + 0.0840i | 1.7335 |
| 7 | 1.3709 − 0.2628i | 1.3958 |
| 8 | 0.1903 − 0.6924i | 0.7181 |
| 9 | −2.0632 − 0.2355i | 2.0766 |
| 10 | 2.5814 + 0.9998i | 2.7683 |
| 11 | 4.0442 + 5.1900i | 6.5796 |
| 12 | −12.2001 + 42.0068i | 43.7426 |
| 13 | −1617.35 − 1024.94i | 1914.77 |
| 14 | 1565320.90 + 3315392.96i | 3666341 |

At n = 9 the orbit passes |z| = 2 — mathematically doomed, by the argument of
section 3. It keeps going anyway, because the colour needs a large |z| to be
accurate. From n = 11 on, the modulus squares almost exactly: 6.58 → 43.74 →
1914.77 → 3.67·10⁶. At n = 14 it crosses the escape radius R = 10⁶.

![Figure 8. The orbit itself, in the plane: it wanders inside the dashed circle |z| = 2 for eight steps, crosses it at z₉ (the point of no return), and leaves the frame on its way to infinity. The dots are the orbit; the blue dot is the parameter c; the orbit starts at z₀ = 0.](math/img/orbit.png)

### Step 3 — the smooth value

log |z₁₄| = log(3.666·10⁶) = 15.114 and log R = log(10⁶) = 13.816, so

ν = 14 − log₂(15.114 / 13.816) = 14 − 0.130 = 13.870

This single float is what the app stores per pixel. Recolouring never re-runs
the iteration; it only maps these stored numbers to colours.

### Step 4 — a position on the palette

The Colours sheet's "density" is a cycle length; the default is 32. The escape
value is divided by it (and shifted by the "shift" control):

t = ν / 32 + 0 = 13.870 / 32 = 0.4334

The Ember palette is a cycle of colour stops, positions 0 to 1:

| position | colour |
| --- | --- |
| 0.00 | #07050A |
| 0.12 | #4A0D0B |
| 0.28 | #B03A05 |
| 0.44 | #EF6C00 |
| 0.58 | #FFC24B |
| 0.68 | #FFF3D0 |
| 0.80 | #EF6C00 |
| 0.91 | #4A0D0B |
| 1.00 | #07050A |

t = 0.4334 falls between the stop at 0.28 (#B03A05, a dark rust) and the stop
at 0.44 (#EF6C00, the app's orange), at a fraction f = (0.4334 − 0.28) /
(0.44 − 0.28) = 0.957 of the way between them. Each channel is interpolated
separately:

red = 176 + 0.957 · (239 − 176) = 236

green = 58 + 0.957 · (108 − 58) = 105

blue = 5 + 0.957 · (0 − 5) = 0

The pixel is drawn as RGB (236, 105, 0) — a bright ember orange, sampled
through a 2048-step lookup table built once per palette, so a repaint of the
whole screen is one array read per pixel. Because the gradient is cyclic —
position 0 and position 1 are the same colour — the fractional part of t is all
that matters, and the palette loops seamlessly.

### The neighbour, and why smooth matters

The pixel one to the right, c = −1.612 + 0.028i, escapes at n = 13 — a whole
band earlier — with ν = 12.828, t = 0.4009, and colour (223, 95, 1). The two
neighbouring pixels differ by only a few percent in every channel, and the step
from n = 14 to n = 13 becomes a gradient across the screen. With plain integer
counts the same two pixels would take the colours (238, 107, 0) and (225, 97, 1)
— and every pixel sharing a count would be *identical*, producing the hard,
striped bands that the smooth value is designed to remove.

### Inside, and in Julia sets

A pixel that never escapes within the budget stores a special value (not a
number), and is painted with the palette's interior colour — near-black on
Ember. And a Julia set pixel goes through exactly the same machinery with the
roles swapped: for the Douady rabbit, c = −0.123 + 0.745i, the starting point
z₀ = 0.3 + 0.3i escapes at n = 15 with ν = 14.952, t = 0.467 — a warm orange
(242, 124, 14), this time between the 0.44 and 0.58 stops. Same kernel, same
smooth value, same palette.

## 7. Julia sets and the dictionary

Fix c and let the pixel be the starting point z₀ instead, and the iteration
z → z² + c draws the *filled Julia set* of c: the set of starting points whose
orbits stay bounded. Julia and Fatou's classification applies. The theorem that
makes the two screens of this app two views of one object is due to [Douady and Hubbard (1982)](#douady-hubbard):

- If c is in the Mandelbrot set, the filled Julia set of c is connected — a
  single piece.
- If c is outside it, the Julia set is totally disconnected — a dust of
  unconnected points, like the Cantor set.

![Figure 9. The Douady rabbit — the Julia set of c = −0.123 + 0.745i, a parameter inside the set. One connected piece.](math/img/rabbit.png)

![Figure 10. The app's "Galaxy" preset — the Julia set of c = 0.285 + 0.01i, a parameter outside the set. The same rule, applied to the same starting values, leaves dust.](math/img/dust.png)

The app's Julia presets on the boundary illustrate the whole spectrum: inside
parameters give loops and spirals, boundary parameters give dendrites and
rabbits, outside parameters give dust. And Tan Lei's theorem gives the eye a
rule of thumb: zoomed deeply enough into M near a boundary point c, the picture becomes the Julia set of c [(Tan Lei, 1990)](#tan-lei). The deep-zoom spirals and the Julia screen are,
in this sense, the same gallery.

## 8. Deep zoom: perturbation and rebasing

Everything above runs in ordinary double-precision floating point, which holds
about sixteen significant digits. Once a view is magnified past roughly 10¹³,
neighbouring pixels differ past the sixteenth digit, a double cannot tell them
apart, and a naive render would collapse into blocks. The app's answer — the
reason it can reach 10²⁹⁵ — is to stop iterating the huge coordinates and start
iterating *offsets* from one reference.

The centre of the view is carried as a high-precision number, with as many
digits as the zoom demands. One orbit, the reference orbit Z₀, Z₁, Z₂, …, is
computed at that precision, once per frame. Every pixel's orbit is then written
as zₙ = Zₙ + dₙ and c = C + dc, where d and dc are small — small enough for
a double. Squaring,

zₙ₊₁ = (Zₙ + dₙ)² + C + dc = (Zₙ² + C) + (2·Zₙ·dₙ + dₙ² + dc)

The first bracket is the reference orbit's own next step, Zₙ₊₁. So the
offsets alone obey

dₙ₊₁ = 2·Zₙ·dₙ + dₙ² + dc

and the huge quantities never appear: the pixel is described by its distance
from the reference, and distances stay small at any depth. The expensive
high-precision work is one orbit per frame, not one per pixel.

![Figure 11. The two magnitudes the deep-zoom kernel carries, step by step, on a scale of decades: |Z|, the shared reference orbit, and |d|, one pixel's offset from it. The offset stays an ordinary double throughout while the reference is the number needing the digits. The parameter here is the centre of the Douady rabbit (Figure 9), which has period 3 — so every third step the reference returns to within 10⁻¹⁵ of zero, the true value becomes smaller than the offset describing it, and the rebase below fires.](animation:perturbation)

The catch is that dₙ grows. Eventually zₙ = Zₙ + dₙ subtracts two nearly
equal numbers and the result is pure rounding error — the classic perturbation
"glitch", historically handled by detecting blotches and computing more
reference orbits. This app uses rebasing instead ([Martin, 2013](#martin); [Zhuoran, 2021](#zhuoran)), community technical notes rather than journal papers — deep-zoom rendering has lived ahead of the literature: whenever the true value
is smaller than the offset describing it, the reference Z₀ = 0 is the better
reference, so the value becomes the new offset and the reference index restarts
at zero. The identity zₙ = Z₀ + zₙ is exact — this is bookkeeping, not
approximation — and a single reference orbit then suffices for the whole image.
The one place the two fractals differ is here: rebasing needs an orbit that
*starts* at zero, a Julia set's reference orbit starts at the view's centre, so
a Julia frame carries the critical orbit (from zero, under the same c) as its
rebase target.

Two more consequences of this design: a zoom animation computes the reference
orbit once and renders every frame against it, because perturbation needs the
reference within reach of every pixel, not at the centre of the frame; and the
zoom floor of the app — span 10⁻²⁹⁵ — exists because the *offsets* themselves
must remain ordinary doubles. Below that, offsets go subnormal and the image
would quietly degrade rather than loudly fail.

## Figures

| Figure | What it is | Source |
| --- | --- | --- |
| 1 | The set at the home view | Rendered with the app’s engine |
| 2 | The orbit of c, animated | Drawn live by the app |
| 3 | Cardioid and period-2 bulb | Rendered with the app’s engine |
| 4 | Integer against smooth escape value | Rendered with the app’s engine |
| 5 | log₂ of the modulus against iteration | Plotted by the app’s engine from the worked example |
| 6 | Escape-time bands at Seahorse Valley | Rendered with the app’s engine |
| 7 | Escape value to colour, animated | Drawn live by the app |
| 8 | The worked example's orbit | Plotted by the app’s engine from the worked example |
| 9 | The Douady rabbit | Rendered with the app’s engine |
| 10 | The "Galaxy" Julia set | Rendered with the app’s engine |
| 11 | Reference orbit and offset, animated | Drawn live by the app |
| Pierre Fatou | Portrait | Photographer unknown. Public domain, via Wikimedia Commons |
| Gaston Julia | Portrait, with Gustav Herglotz | Konrad Jacobs, Erlangen. [CC BY-SA 2.0 DE](https://creativecommons.org/licenses/by-sa/2.0/de/deed.en), via Wikimedia Commons |
| Benoît Mandelbrot | Portrait | Rama. [CC BY-SA 2.0 FR](https://creativecommons.org/licenses/by-sa/2.0/fr/deed.en), via Wikimedia Commons |
| Adrien Douady | Portrait, 1968 | George Bergman. [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/), via Wikimedia Commons |
| John H. Hubbard | Portrait, 2011 | Mathematisches Forschungsinstitut Oberwolfach. [CC BY-SA 2.0 DE](https://creativecommons.org/licenses/by-sa/2.0/de/deed.en), via Wikimedia Commons |
| Heinz-Otto Peitgen | Portrait | Peter Rigaud. [CC BY-SA 3.0 DE](https://creativecommons.org/licenses/by-sa/3.0/de/deed.en), via Wikimedia Commons |
| Tan Lei | Portrait | Renate Schmid, © Mathematisches Forschungsinstitut Oberwolfach. [CC BY-SA 2.0 DE](https://creativecommons.org/licenses/by-sa/2.0/de/deed.en), via Wikimedia Commons |
| Mitsuhiro Shishikura | Portrait | Renate Schmid, © Mathematisches Forschungsinstitut Oberwolfach. [CC BY-SA 2.0 DE](https://creativecommons.org/licenses/by-sa/2.0/de/deed.en), via Wikimedia Commons |
| Jean-Christophe Yoccoz | Portrait | Renate Schmid, © Mathematisches Forschungsinstitut Oberwolfach. [CC BY-SA 2.0 DE](https://creativecommons.org/licenses/by-sa/2.0/de/deed.en), via Wikimedia Commons |

## References

{#brooks-matelski} Brooks, R., and Matelski, J. P. (1981). The dynamics of 2-generator subgroups
of PSL(2, C). In *Riemann Surfaces and Related Topics: Proceedings of the 1978
Stony Brook Conference*, Annals of Mathematics Studies 97, Princeton
University Press, 65–71. (Contains the first published picture of the
Mandelbrot set.)

{#dewdney} Dewdney, A. K. (1985). Computer Recreations: a computer microscope zooms in for
a look at the most complex object in mathematics. *Scientific American* 253,
August 1985.

{#douady-hubbard} Douady, A., and Hubbard, J. H. (1982). Itération des polynômes quadratiques
complexes. *Comptes Rendus de l'Académie des Sciences, Paris* 294, 123–126.
See also: Douady, A., and Hubbard, J. H. (1984/85). *Étude dynamique des
polynômes complexes*. Publications Mathématiques d'Orsay 84-02 and 85-04.

{#ewing-schober} Ewing, J. H., and Schober, G. (1992). The area of the Mandelbrot set.
*Numerische Mathematik* 61, 59–72. DOI [10.1007/BF01385497](https://doi.org/10.1007/BF01385497).

{#fatou} Fatou, P. (1919–1920). Sur les équations fonctionnelles. *Bulletin de la
Société Mathématique de France* 47, 161–271, and 48, 33–94 and 208–314.

{#julia} Julia, G. (1918). Mémoire sur l'itération des fonctions rationnelles. *Journal
de Mathématiques Pures et Appliquées* (8th series) 1, 47–245.

{#mandelbrot-1980} Mandelbrot, B. B. (1980). Fractal aspects of the iteration of z → λz(1 − z)
for complex λ and z. *Annals of the New York Academy of Sciences* 357,
249–259. DOI [10.1111/j.1749-6632.1980.tb29690.x](https://doi.org/10.1111/j.1749-6632.1980.tb29690.x).

{#mandelbrot-1982} Mandelbrot, B. B. (1982). *The Fractal Geometry of Nature*. W. H. Freeman,
San Francisco.

{#martin} Martin, K. I. (2013). *Perturbation theory for deeply-zoomed fractals*.
Technical notes accompanying the program Kalles Fraktaler.

{#zhuoran} Zhuoran (2021). *Rebasing: a simpler treatment of perturbation glitches*.
fractalforums.com.

{#peitgen-richter} Peitgen, H.-O., and Richter, P. H. (1986). *The Beauty of Fractals*. Springer,
Berlin.

{#peitgen-saupe} Peitgen, H.-O., and Saupe, D., eds. (1988). *The Science of Fractal Images*.
Springer, New York. DOI [10.1007/978-1-4612-3784-6](https://doi.org/10.1007/978-1-4612-3784-6).

{#shishikura} Shishikura, M. (1998). The Hausdorff dimension of the boundary of the
Mandelbrot set and Julia sets. *Annals of Mathematics* 147, 225–267.
DOI [10.2307/121009](https://doi.org/10.2307/121009).

{#tan-lei} Tan Lei (1990). Similarity between the Mandelbrot set and Julia sets.
*Communications in Mathematical Physics* 134, 587–617. DOI [10.1007/BF02098448](https://doi.org/10.1007/BF02098448).

{#yoccoz} Yoccoz, J.-C. (1994). Mandelbrot set and Julia sets. In Devaney, R. L., ed.,
*Complex Dynamical Systems*, Proceedings of Symposia in Applied Mathematics 49,
American Mathematical Society, 1–12.

Digital object identifiers are listed where a publisher has assigned one. The
1918–1923 journal issues (Julia, Fatou), the 1981 conference volume (Brooks and
Matelski), the 1986 and 1982 trade books, the 1985 magazine column and the
community technical notes predate DOI registration, and none exists for them.
