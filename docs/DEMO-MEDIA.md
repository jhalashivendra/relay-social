# Demo assets

The images in `app/src/main/assets/demo` depict fictional people and scenarios. They were generated with the built-in imagegen tool as three photographic atlases. FFmpeg separated the grid cells into JPEGs. No real employee data was used.

## person0.jpg through person8.jpg

Create one square photographic contact sheet as the avatar atlas texture for a fictional corporate social Android app. A strict 3 by 3 grid (9 equal square photos, rows and columns align exactly with thirds of canvas), no gutters, borders, labels, rounding, no text, no logos. Nine different candid smiling adult tech professionals. Each photo is a vibrant street or outdoors editorial headshot, different rich colored natural backgrounds, fully centered head in middle 65% of each square for circular crop. Row 1 left to right: Indian man short curls trimmed beard with glasses olive crewneck; South Asian woman with loose wavy dark hair golden light in off white jacket; East Asian man in navy shirt clear glasses. Row 2: Black woman small braids amber shirt; European man wavy chestnut hair short beard teal shirt; East Asian woman long hair red top. Row 3: Middle eastern man beard green outdoors; Latina woman short bob light pink shirt; Black man with round eyeglasses dark curly hair. Natural sunlit skin, modern color film, believable texture. All fictional faces.

## scene0.jpg through scene3.jpg

One high resolution square 2 by 2 photographic atlas, four EXACTLY equal square full bleed different photographs, no gutters, no borders, no words or captions, no logos. For a fictional social media app. Each is an art-directed, contemporary vivid professional lifestyle photo, shot on film, with memorable detailed real-world texture. Top left photo: joyful group selfie of five good friends in their late twenties in casual colorful hiking clothes, a South Asian woman with dark wavy hair in front smiling, facing camera on a hike high above the Pacific coast at golden hour, green dramatic cliffs, orange sky, blue ocean; candid and close, warm sunlit friendly faces. Top right photo: beautifully composed brutalist triangular futuristic glass tech campus exterior with white faceted diamond roof and green trees, tiny people and blue sky sunny light. Bottom left photo: small orange and silver robotic arm that grips a little bright lime green cube on a messy maker's workbench, rich teal and orange lighting, cinematic closeup shot with bokeh. Bottom right photo: colourful overhead shot on dark wood of a shared lunch party of South Indian food, many bowls and silver plates of dosas, chutneys, colorful curries and steaming chai with side shadows. Keep every main subject centered in its quadrant. No text anywhere.

## scene4.jpg through scene12.jpg

A photo texture atlas for a fictional social media Android app. Make one very high resolution square image, precisely divided into a 3x3 grid of NINE equal-sized, edge-to-edge square photographs for different posts and stories. No borders or division lines, no typography or labels, no logos. Vivid upbeat and evocative, beautifully framed, real photography, confident colors, wonderful natural light, grain and texture. Row 1: dramatic cliffs of Big Sur Pacific Coast with a hiking trail above golden sea at sunset; vibrant Taipei city lights in the blue hour, skyscraper and red paper lanterns; closeup cappuccino beautiful flower latte art on a sunlit cafe table. Row 2: modern geometric white interior three-story atrium of a California tech campus with lush trees and people; three cheerful young adult women teammates playing table tennis at work; a fluffy cheerful golden retriever dog with a blue bandana. Row 3: closeup of detailed homemade mechanical keyboard with cream and teal keycaps and an orange key; a small happy group of diverse adult coworkers planting trees on a sunny day together in the woods; the Alps with soft pink snowy peaks and pine forest at dawn. Center subjects in each square. No writing.

## clip0.mp4 through clip2.mp4

Original silent procedural motion studies, generated with custom C++ rendering code and encoded with FFmpeg. Subjects include a particle knot, a sunset and a wave field.

The renderer source is under [motion](motion/). With a C++17 compiler and FFmpeg, the following commands produce a new copy of the particle loop. Run from the project root. The first argument selects the scene (0, 1 or 2).

```sh
c++ -O3 -std=c++17 docs/motion/motion.cpp -o /tmp/relay-motion
/tmp/relay-motion 0 0 240 240 | ffmpeg -f rawvideo -pix_fmt rgb24 -s 720x1280 -r 30 -i - -c:v libx264 -pix_fmt yuv420p -movflags +faststart /tmp/relay-knot.mp4
```
