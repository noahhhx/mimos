# Fuel targets

Fuel targets give a calorie, carb, protein, and fat figure for each day,
beside what you planned and logged. It rises on training days. Mimos calls
it **Fuel for the day**: information, not a score. Nothing turns red or
green, and nothing counts streaks.

Targets are off until you turn them on, and no page shows them until
then.

## Turn targets on

1. Open the profile menu at the top right and choose **Fuel**.
2. Select **Show fuel targets**.
3. Under **About you**, enter your **Weight (kg)** and choose your sex, or
   **Prefer not to say**. **Body fat (%)** and **FTP (watts)** are
   optional; see [Where the numbers come from](#where-the-numbers-come-from).
4. Under **Your goal**, choose one of the four goals. The goal sets
   **Protein (g per kg)**; edit it from 1.2 to 3.0.
5. Choose **Save**.

To turn targets off, clear **Show fuel targets** and choose **Save**. Your
other settings are kept.

Fuel settings and training are yours alone. In a
[household](household.md), everyone has their own, and
[plugins](plugins.md) never see them.

## The four goals

| Goal                      | Energy for the rest of the day | Protein to start with |
| ------------------------- | ------------------------------ | --------------------- |
| **Fuel my training**      | 45 kcal per kg of fat-free mass | 1.6 g per kg         |
| **Lose weight gradually** | 40 kcal per kg of fat-free mass | 2.0 g per kg         |
| **Lose weight faster**    | 35 kcal per kg of fat-free mass | 2.2 g per kg         |
| **Gain weight**           | 50 kcal per kg of fat-free mass | 1.8 g per kg         |

Every goal adds the full energy of your training on top, so any deficit
comes from the rest of the day, never from training. No goal goes below
35 kcal per kg of fat-free mass, a margin above the level where low energy
starts to harm health and performance.

## Where you see your targets

### On the plan

With targets on, the [plan](planning.md)'s table has two rows above the
meals:

- **Training**: each day's sessions, such as "Ride 90 min", or **Rest**.
- **Planned**: the calories you'll eat if you eat what you planned,
  against **Fuel for the day**, such as "2244 of 3706 kcal". See
  [Your planned total](planning.md#your-planned-total).

Select a day, by its name or either row, to see its training (each marked
**By hand** or [**intervals.icu**](#bring-in-training-from-intervalsicu))
and a table of **Fuel for the day** and **Planned**, each with calories,
protein, carbs, and fat.

![The plan with Tuesday selected: its 90-minute ride, and its fuel for the day against what's planned](../assets/screenshots/fuel-plan.png)

In a shared household, these show in **Mine** only.

### In the log

In the [food log](log.md), the week's table shows each day's **Fuel for
the day** under what you logged. A day with nothing logged keeps its
dash.

![The log's week: two meals logged on Monday, and each day's fuel for the day](../assets/screenshots/fuel-log.png)

## Add your training

Mimos counts the training you add to a day.

1. Open **Plan** and select the day, by its name or **Training** row.
2. Choose **+ Add training**.
3. Choose the **Sport**: Ride, Run, Swim, Strength, or Other.
4. Enter the **Minutes**, from 1 to 1440.
5. Choose the **Intensity**:
    - **Easy**: a recovery spin or a gentle jog; you could chat all the way.
    - **Endurance**: a steady session you could keep up for hours.
    - **Hard**: intervals, a race, or anything near your limit.
6. Choose **Add**.

**Fuel for the day** changes at once. A day can hold several sessions,
which add up. **✕** takes one out. Training from intervals.icu has no
**✕**: change it there.

## Bring in training from intervals.icu

Mimos can bring in training you plan or record in
[intervals.icu](https://intervals.icu). Planned workouts count until you
do them; a recorded activity then counts instead.

1. In intervals.icu, open **Settings**, then **Developer Settings**. Copy
   your **Athlete ID** (it starts with `i`, such as `i12345`) and your
   **API key**.
2. In Mimos, open the profile menu, choose **Fuel**, and find
   **intervals.icu** below your settings.
3. Enter the **Athlete ID** and **API key**, and choose **Connect**.

Mimos checks the key before saving it, then brings in your training at
once. It keeps the key encrypted and never shows it again.

![The Fuel page's intervals.icu section: connected as i1, with the last sync time, Refresh, and Disconnect](../assets/screenshots/fuel-intervals.png)

### What comes across

- Planned workouts and completed activities from a week ago to two weeks
  ahead. They show on the plan marked **intervals.icu**, without **✕**:
  change them in intervals.icu, and Mimos follows.
- Your body fat, if you log it there. While **Body fat (%)** is empty in
  your settings, targets use it, and the Fuel page says so.
- Your weight, sex, and cycling FTP. Mimos never changes your settings
  with these by itself: where one differs, the Fuel page shows it beside
  the field with **Use it**, which copies it in. Choose **Save** to keep
  it.

Activities that reach intervals.icu from Strava don't come across, since
intervals.icu doesn't pass them on, so they don't count toward your
targets. Connect your watch or bike computer to intervals.icu directly
(in **Settings**, for example with Garmin Connect) instead.

Mimos checks for changes every half hour unless your server says
otherwise. **Refresh** checks at once. The Fuel page says when training
last came across.

### When something goes wrong

- **intervals.icu asked Mimos to wait.** Mimos waits until the time it
  shows, then carries on.
- **intervals.icu could not be reached.** Mimos tries again at the next
  check. Your training so far stays.
- **intervals.icu no longer accepts this API key.** The key was changed
  or removed, or the server can no longer read the saved one. Enter it
  again and choose **Connect**. Until then nothing new comes across, and
  training already brought in stays.

### Disconnect

Choose **Disconnect**, then **Yes, disconnect**. Mimos forgets your key
and removes training from intervals.icu. Training you added by hand
stays.

## Where the numbers come from

Targets are worked out from your settings and the day's training each
time you look, so changes reach every day at once.

### Calories

```
calories = goal level × fat-free mass + training energy
```

**Fat-free mass** is your weight minus your body fat. If you leave
**Body fat (%)** empty, Mimos uses your latest body fat from
intervals.icu, if you've connected it and log it there; otherwise it
assumes 15% for men, 25% for women, and 20% if you'd rather not say.

**Training energy** is worked out for each session, from the first of
these that it has:

- **The work you did.** An activity from intervals.icu recorded with a
  power meter carries its work in kilojoules, and Mimos uses it as it is
  (see below for why kilojoules count as kilocalories).
- **The calories intervals.icu reported** for an activity without power
  data, such as a run, or a ride without a power meter. These come from
  your watch or bike computer, which measured the session; Mimos prefers
  them to a guess at how hard it was.
- **A ride, with your FTP set.** This is how planned rides count. Your
  FTP times a share of it for the intensity (55% for easy, 68% for
  endurance, 85% for hard), times the minutes, gives the work you do in
  kilojoules. Mimos counts that as the same number of kilocalories: the
  body turns about a quarter of the energy it burns into work on the
  pedals, and that quarter almost exactly cancels the 4.184 kilojoules in
  a kilocalorie.
- **Anything else**: an estimate from your weight, the minutes, and the
  intensity, using typical values from the Compendium of Physical
  Activities. A session from intervals.icu with no intensity counts as
  endurance.

For example, a 70 kg rider with 15% body fat who chooses **Fuel my
training** has 59.5 kg of fat-free mass, so a rest day comes to 45 × 59.5,
or about 2678 kcal. With an FTP of 280 watts, a 90-minute endurance ride
is about 1028 kJ of work, so that day comes to about 3706 kcal.

### Carbs

Carbs follow published ranges for how much you train that day, counting
every session's minutes together:

| Training that day     | Carbs           |
| --------------------- | --------------- |
| None                  | 3–5 g per kg    |
| Less than 75 minutes  | 5–7 g per kg    |
| 75 minutes to 4 hours | 6–10 g per kg   |
| 4 hours or more       | 8–12 g per kg   |

### Protein

Protein is your **Protein (g per kg)** setting times your weight.

### Fat, and how the three fit

Mimos fills the day's calories in this order:

1. Protein comes first.
2. Carbs take what's left once fat has 25% of the calories, kept within the
   day's carb range.
3. Fat takes the rest.

The calories never change. If that leaves fat below 20% or above 35% of
the day's calories, carbs move outside their range by the smallest amount
that brings fat back between 20% and 35%. This happens most with
**Gain weight**, or with a high protein setting.

The 70 kg rider's rest day has 112 g of protein and 350 g of carbs, the top
of its 3–5 g per kg range, which leaves 92 g of fat, 31% of the calories.
The ride day has 583 g of carbs, inside its 6–10 g per kg range, and 103 g
of fat, 25% of the calories.

## Sources

- **Energy availability**, the idea behind the goal levels: Loucks, Kiens,
  and Wright, "Energy availability in athletes", *Journal of Sports
  Sciences* 29, supplement 1 (2011); and the International Olympic
  Committee's 2023 consensus statement on Relative Energy Deficiency in
  Sport (REDs), *British Journal of Sports Medicine* 57 (2023).
- **The levels 45, 40, and 35** match TrainerRoad's nutrition calculator.
  The level 50 for **Gain weight** is Mimos's own, worked out from two
  sources: energy balance sits near 45 in healthy young adults (Loucks
  and colleagues, above), so 50 adds about 300 kcal a day for a 70 kg
  rider; and Slater and colleagues advise starting a gain at about 360 to
  480 kcal a day ("Is an energy surplus required to maximize skeletal
  muscle hypertrophy associated with resistance training", *Frontiers in
  Nutrition* 6, 2019), so 50 is a cautious start.
- **Carb ranges**: Burke, Hawley, Wong, and Jeukendrup, "Carbohydrates for
  training and competition", *Journal of Sports Sciences* 29, supplement 1
  (2011); and Thomas, Erdman, and Burke, "Nutrition and Athletic
  Performance", the joint position of the American College of Sports
  Medicine, the Academy of Nutrition and Dietetics, and Dietitians of
  Canada, *Medicine & Science in Sports & Exercise* 48 (2016).
- **Training energy without power**: the Compendium of Physical
  Activities.

Fuel targets are a starting point drawn from sports nutrition guidance,
not medical advice. If you have a health condition, or a history of
disordered eating, talk to a doctor or a sports dietitian before you use
them.
