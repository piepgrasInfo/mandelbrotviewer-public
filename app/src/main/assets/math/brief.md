# The mathematics, in brief

The picture on the main screen answers one very simple question. Take a complex
number c — think of it as a point in the plane — and repeatedly apply the rule

z → z² + c

starting from z = 0. So z₁ = c, z₂ = z₁² + c, z₃ = z₂² + c, and so on. This
sequence is called the *orbit* of c. Two things can happen:

- The orbit stays small forever, wandering in a bounded region of the plane.
- The orbit runs away towards infinity, faster and faster.

The black shape is the set of all c whose orbit stays bounded: the Mandelbrot
set. Each pixel of the screen stands for one value of c, and everything outside
the black region is coloured by *how fast* its orbit escapes. That is the whole
recipe behind the picture.

An orbit is a sequence rather than a shape, which is the hard part to picture
from a still figure. This one runs:

![The orbit of c under z → z² + c, one step at a time. The dashed circle is |z| = 2 — the point of no return. Try each of the three parameters: one wanders forever, one falls into a repeating cycle, and one crosses the circle and is gone. The whole picture is this sequence, run once per pixel.](animation:orbit)

## Why 2 is the point of no return

Squaring a number with |z| > 2 and adding c cannot bring it back: once the orbit
is farther than 2 from the origin (and farther than |c|), squaring dominates and
the next step is even farther out, so the orbit grows without limit. A point
whose orbit ever passes 2 is therefore doomed; a point that never does may still
be in the set. That is why the entire set fits inside the disc of radius 2.

## Where the colours come from

For a pixel outside the set, the app counts how many iterations it takes for the
orbit to grow beyond a large radius, and refines that count to a fractional value
(a pixel that escaped "almost a step earlier" gets a number between the two).
This smooth value is divided by the colour density, shifted by the colour offset,
and the result is looked up on a cyclic colour gradient: the palette you choose in
the Colours sheet. Pixels whose orbits never escape — the inside — get the
interior colour. Neighbouring pixels usually differ by a fraction of a step, so
the count varies smoothly and the gradient comes out as flowing bands instead of
stripes.

**The orbit itself is then thrown away.** All the renderer keeps of it is that
one number, and a frame is an array of them — one per pixel. That is why
changing the palette recolours the picture instantly instead of recomputing it:
the arithmetic has already happened, and the colours are only a lookup on what it
left behind. Here is a line of pixels crossing the boundary, with the number
behind each colour drawn underneath:

![Above: the colours the app paints along one horizontal line crossing the edge of the set. Below: the smooth escape value behind each pixel — the same numbers, drawn as a graph. The bands are not an effect applied on top of the mathematics; they are the mathematics, looked up on a palette.](animation:escape-to-colour)

## Julia sets

The Julia screen holds c fixed and lets the *pixel* be the starting point instead.
Every point of the Mandelbrot set is the c of a different Julia set: a c inside
the set gives a connected shape, a c outside gives a cloud of unconnected dust —
the same formula, drawn the other way round.

## Deep zoom

Past about 10¹³ magnification, ordinary floating-point numbers cannot tell two
neighbouring pixels apart. The app therefore carries the centre of the view at
hundreds of decimal digits and computes every pixel as a *small offset* from a
single high-precision reference orbit. The offsets stay small and ordinary no
matter how deep you go, which is what makes the Deep dive landmark — a
magnification of 10¹⁰⁰ — possible on a phone.

This is where orbits stop being one-per-pixel. At depth the expensive
high-precision orbit is computed **once for the whole frame**, and every pixel is
described by its distance from it:

![The two numbers the deep-zoom kernel carries: |Z|, the one shared reference orbit, and |d|, a single pixel's offset from it — on a scale of decades, because they differ by about fifteen of them. The reference here belongs to a period-3 point, so every third step it returns almost exactly to zero; when it does, the reference is smaller than the correction describing it, and the renderer rebases.](animation:perturbation)

## Figures

| Figure | What it is | Source |
| --- | --- | --- |
| 1 | The orbit of c, animated | Drawn live by the app |
| 2 | Escape value to colour, animated | Drawn live by the app |
| 3 | Reference orbit and offset, animated | Drawn live by the app |

