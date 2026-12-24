---
parent: manual
position: 2
---

# Wires & Junctions

## Wires

- Drag from an output tile (right side of a card) to an input tile (left side of another card).
- Items ride a belt, closer together the more flow, and fluids run through a pipe that gets wider. The arrows, the pipe's rim and the rate turn orange when a wire carries less than is needed. **Settings** > **Belts and Pipes** switches back to plain lines, which turn red instead.

## Shift + Drag: Connect and Balance

- Hold **Shift** while connecting and the machine count on the other end is set so supply and demand match.
- Example: a Chemical Reactor making 500 mB/s wired with Shift to a Distillation Tower using 100 mB/s sets the tower count to 5.

## Junctions

- **Double-Click Wire**: Adds a junction to split and tidy wires.
- **Left-Click Badge**: Enter an amount (such as 64 items or 10,000 mB) to see how long it takes (ET).
- A junction with no supplier shows how long a stock lasts (DT).
- **Right-Click Junction**: **Name & Supply...** sets an endless or fixed supply, a fixed drain or a void.
- **Shift + Right-Click**: Reset the amount to 0.

## Sources and Drains

- A junction set to a supply, drain or void shows as one tile with its item, the rate over its wire and a mark: ∞ for endless, Fixed for a fixed supply, Drain for a fixed drain, Void for a void. When less flows than you set, it says so: "of 0.5/s". Sources are blue, drains amber, voids purple.
- Right-click a slot and choose **Take from Outside** or **Send Out** to add one, set to what the slot still lacks or has left over.
- In the **Overview**, what a source gives counts as an Input and what a drain takes as an Output.

## Cutting Wires

- **Right-click** a wire to cut it, or right-click a slot for its menu: cut wires or throw away extra.
