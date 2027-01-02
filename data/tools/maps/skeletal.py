"""
Turns the animations of the newer cache that move bones into the frames that the 377 client plays.

A newer model can hang every vertex on several bones, with a share for each, and its animation holds curves for the
bones. A 377 model gives every vertex one label, and a frame turns and moves whole labels. So the vertices that move
nearly alike get a label of their own, and each frame gets the turn and the move that fit them best.
"""
import math
import struct

from cache_files import number, u16

# A 377 rig counts its steps in one byte, and a label takes four of them: find the pivot, stretch, turn, and move.
MOST_LABELS = 60
STEPS = bytes([0, 3, 2, 1])
MOST_STEPS = 255
# The steps that are left make faces fade. Those that always fade alike share one. With many of them there are fewer
# labels, but never fewer than these.
LEAST_LABELS = 40
MOST_FADES = MOST_STEPS - LEAST_LABELS * len(STEPS)
FADE = 5
# The client multiplies the amount of a fade by eight. At 32 of them a face is not to be seen.
WHOLE_FADE = 32
# The amount that leaves the size of a label as it is.
FULL_SIZE = 128
# Cycles of 20 milliseconds that a frame stays, unless the animation has too many frames for that.
FRAME_CYCLES = 3
MOST_FRAMES = 255
# Vertices that are this close to their place, as the square of the distance, need no label of their own.
CLOSE_ENOUGH = 1
# A label that shrinks to less than this is not to be seen.
HIDDEN = 0.004
# How often the groups of vertices are improved.
ROUNDS = 3
BONE_CURVES, FADE_CURVES = 1, 4
SAME = ((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0))
SINES = [int(65536 * math.sin(angle * 0.0030679615)) for angle in range(2048)]
COSINES = [int(65536 * math.cos(angle * 0.0030679615)) for angle in range(2048)]


def multiply(a, b):
    """The product of two transforms, each three rows with the move in the last column."""
    return tuple(tuple(row[0] * b[0][i] + row[1] * b[1][i] + row[2] * b[2][i] + (row[3] if i == 3 else 0)
                       for i in range(4)) for row in a)


def invert(m):
    (a, b, c, x), (d, e, f, y), (g, h, i, z) = m
    scale = 1 / (a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g))
    rows = (((e * i - f * h) * scale, (c * h - b * i) * scale, (b * f - c * e) * scale),
            ((f * g - d * i) * scale, (a * i - c * g) * scale, (c * d - a * f) * scale),
            ((d * h - e * g) * scale, (b * g - a * h) * scale, (a * e - b * d) * scale))
    return tuple((*row, -(row[0] * x + row[1] * y + row[2] * z)) for row in rows)


def nearest_turn(m):
    """The rotation closest to a matrix, without its scale and shear."""
    for _ in range(12):
        flipped = invert(m)
        following = tuple((*((m[row][i] + flipped[i][row]) / 2 for i in range(3)), 0) for row in range(3))
        change = max(abs(following[row][i] - m[row][i]) for row in range(3) for i in range(3))
        m = following
        if change < 1e-6:
            break
    return m


def stretch(m):
    """How much longer a transform makes the three axes, which hides a part of the model where it is zero."""
    return tuple(math.sqrt(sum(row[axis] ** 2 for row in m)) for axis in range(3))


def angles(m):
    """The angles of a rotation in the order in which the client turns: around z, x and y, 256 to a full turn."""
    x = -math.asin(max(-1, min(1, m[1][2])))
    if abs(m[1][2]) < 0.99999:
        z, y = math.atan2(-m[1][0], m[1][1]), math.atan2(m[0][2], m[2][2])
    else:
        z, y = 0, math.atan2(-m[2][0], m[0][0])
    return tuple(round(angle * 128 / math.pi) & 255 for angle in (x, y, z))


def turn(vertex, pivot, size, turned):
    """What `applyTransformation` of the client's Model makes of a vertex, with the same rounding."""
    x, y, z = (int((vertex[i] - pivot[i]) * size[i] / FULL_SIZE) for i in range(3))
    around_x, around_y, around_z = (angle * 8 for angle in turned)
    if around_z:
        sine, cosine = SINES[around_z], COSINES[around_z]
        x, y = y * sine + x * cosine >> 16, y * cosine - x * sine >> 16
    if around_x:
        sine, cosine = SINES[around_x], COSINES[around_x]
        y, z = y * cosine - z * sine >> 16, y * sine + z * cosine >> 16
    if around_y:
        sine, cosine = SINES[around_y], COSINES[around_y]
        x, z = z * sine + x * cosine >> 16, z * cosine - x * sine >> 16
    return x + pivot[0], y + pivot[1], z + pivot[2]


class Rig:
    """The bones of a newer rig, which are stored behind its steps, and where they are in the model at rest."""

    def __init__(self, data):
        steps = data[0]
        at = 1 + 2 * steps
        # The labels of the faces that each step fades.
        self.faded = {}
        for step in range(steps):
            size = data[1 + steps + step]
            if data[1 + step] == FADE:
                self.faded[step] = list(data[at:at + size])
            at += size
        count, poses = u16(data, at), data[at + 2]
        if not count or poses != 1:
            raise ValueError(f"rig has {count} bones and {poses} poses")
        at += 3
        self.parents, local = [], []
        for _ in range(count):
            parent = u16(data, at)
            values = struct.unpack_from(">16f", data, at + 2)
            matrix = tuple(tuple(values[column * 4 + row] for column in range(4)) for row in range(3))
            self.parents.append(None if parent == 0xffff else parent)
            local.append(matrix)
            # A matrix and a direction that nothing needs.
            at += 2 + 76
        if at != len(data):
            raise ValueError("rig has bytes left over")
        self.rest = self.place(local)
        self.back = [invert(matrix) for matrix in self.rest]

    def place(self, matrices):
        """The transforms of all bones in the model, from those that are relative to the parent of each."""
        placed = [None] * len(matrices)

        def find(bone):
            if placed[bone] is None:
                parent = self.parents[bone]
                placed[bone] = matrices[bone] if parent is None else multiply(find(parent), matrices[bone])
            return placed[bone]

        return [find(bone) for bone in range(len(matrices))]

    def fades(self, motions):
        """The steps that fade faces in any of the animations, as one step and the labels of all that do it alike."""
        alike = {}
        for step, labels in self.faded.items():
            course = tuple(tuple(motion.fade(step, time) for time in range(0, motion.last + 1, FRAME_CYCLES))
                           for motion in motions)
            if any(map(any, course)):
                alike.setdefault(course, (step, []))[1].extend(labels)
        if len(alike) > MOST_FADES:
            raise ValueError(f"faces fade in {len(alike)} different ways")
        return list(alike.values())


class Curve:
    """How one number of a bone changes over time: cubic pieces between points."""

    def __init__(self, data, at):
        count, weighted = u16(data, at), data[at + 5]
        if weighted:
            raise ValueError("curve has a kind that no known animation uses")
        self.points = [struct.unpack_from(">h5f", data, at + 6 + i * 22) for i in range(count)]
        self.end = at + 6 + count * 22

    def at(self, time):
        points = self.points
        if time <= points[0][0]:
            return points[0][1]
        if time >= points[-1][0]:
            return points[-1][1]
        i = next(i for i in range(len(points) - 1) if time < points[i + 1][0])
        (start, low, _, _, run, rise), (end, high, run_in, rise_in, _, _) = points[i], points[i + 1]
        if run == 0 and rise == 0:
            return low
        if run > 3e38 and rise > 3e38:
            return low if time == start else high
        length = end - start
        away = rise / run * length if run else 0
        into = rise_in / run_in * length if run_in else 0
        part = (time - start) / length
        rest = high - low
        return low + part * (away + part * (3 * rest - 2 * away - into + part * (away + into - 2 * rest)))


class Motion:
    """An animation of bones."""

    def __init__(self, data):
        self.rig = u16(data, 1)
        self.last = u16(data, 5)
        self.curves, self.faders = {}, {}
        at = 10
        for _ in range(u16(data, 8)):
            kind = data[at]
            wide = data[at + 1] & 0x80
            bone = u16(data, at + 1) - 0xc000 if wide else data[at + 1] - 64
            at += 3 if wide else 2
            curve = Curve(data, at + 1)
            if kind == BONE_CURVES:
                # From 1 on: turn around x, y and z, move along them, and stretch along them.
                self.curves.setdefault(bone, {})[data[at]] = curve
            elif kind == FADE_CURVES:
                self.faders[bone] = curve
            at = curve.end
        if at != len(data):
            raise ValueError("animation has bytes left over")

    def fade(self, step, time):
        """How much a step of the rig fades its faces at a time, as the amount of a 377 frame."""
        return round(self.faders[step].at(time) * WHOLE_FADE) if step in self.faders else 0

    def pose(self, rig, time):
        """How far every bone is from its place at rest, as transforms of the vertices of a newer model."""
        local = []
        for bone in range(len(rig.parents)):
            x, y, z, *move, wide, high, deep = (self.curves[bone][kind].at(time) for kind in range(1, 10))
            sx, cx, sy, cy, sz, cz = (part(angle) for angle in (x, y, z) for part in (math.sin, math.cos))
            # Around z first, then x, then y. Then the stretch and the move.
            local.append(((wide * (cy * cz + sy * sx * sz), wide * (sy * sx * cz - cy * sz), wide * sy * cx, move[0]),
                          (high * cx * sz, high * cx * cz, high * -sx, move[1]),
                          (deep * (cy * sx * sz - sy * cz), deep * (sy * sz + cy * sx * cz), deep * cy * cx, move[2])))
        return [multiply(placed, back) for placed, back in zip(rig.place(local), rig.back)]


def flip(m):
    """The same transform for model vertices, whose y and z point the other way than those of the bones."""
    signs = 1, -1, -1
    return tuple(tuple(m[row][i] * signs[row] * (signs[i] if i < 3 else 1) for i in range(4)) for row in range(3))


def blend(weights, pose):
    """The transform of a vertex: the sum of those of its bones, by their share."""
    return tuple(tuple(sum(share * pose[bone][row][i] for bone, share in weights) for i in range(4))
                 for row in range(3))


class Skin:
    """The vertices of the models that make up one NPC or graphic, and the labels that they share."""

    def __init__(self, models, poses, fades):
        """
        :param models: for every model its vertices, and the bones of each with their shares, which add up to 1.
        :param poses: some poses of the animations it plays, to see which vertices move alike.
        :param fades: the steps of the newer rig that fade faces, from `Rig.fades`.
        """
        self.fades = fades
        self.most_labels = min(MOST_LABELS, (MOST_STEPS - len(fades)) // len(STEPS))
        self.vertices = [vertex for vertices, _ in models for vertex in vertices]
        self.weights = [weights for _, shares in models for weights in shares]
        if not all(self.weights):
            raise ValueError("model has vertices without a bone")
        labels = self._labels(poses)
        self.labels, at = [], 0
        for vertices, _ in models:
            self.labels.append(bytes(labels[at:at + len(vertices)]))
            at += len(vertices)
        self.members = [[i for i, label in enumerate(labels) if label == wanted] for wanted in range(max(labels) + 1)]
        # The client finds the middle of a label in whole numbers, and its division rounds towards zero.
        self.pivots = [tuple(int(sum(self.vertices[i][axis] for i in members) / len(members)) for axis in range(3))
                       for members in self.members]
        self.shares = [self._middle(members) for members in self.members]
        # The largest and the mean distance between a baked vertex and where the newer client has it.
        self.furthest, self.total, self.measured = 0, 0, 0

    def _middle(self, members):
        sums = {}
        for i in members:
            for bone, share in self.weights[i]:
                sums[bone] = sums.get(bone, 0) + share / len(members)
        return sorted(sums.items())

    def _miss(self, i, blended, moved, most=math.inf):
        """
        The largest squared distance over all poses between where a vertex goes and where it would go with a label that
        moves like the given one. Stops at the first one that is not below most.
        """
        x, y, z = self.vertices[i]
        worst = 0
        for (a, b, c), (at_x, at_y, at_z) in zip(blended, moved[i]):
            miss = ((a[0] * x + a[1] * y + a[2] * z + a[3] - at_x) ** 2
                    + (b[0] * x + b[1] * y + b[2] * z + b[3] - at_y) ** 2
                    + (c[0] * x + c[1] * y + c[2] * z + c[3] - at_z) ** 2)
            if miss > worst:
                worst = miss
                if worst >= most:
                    break
        return worst

    def _labels(self, poses):
        """
        Splits the vertices into groups that move nearly alike in the given poses: starts new groups at the vertex that
        is the furthest from where its group takes it, and then moves the middles of the groups a few times.
        """
        poses = [[flip(matrix) for matrix in pose] for pose in poses]
        everyone = range(len(self.vertices))
        moved = []
        for (x, y, z), weights in zip(self.vertices, self.weights):
            matrices = [blend(weights, pose) for pose in poses]
            moved.append([tuple(row[0] * x + row[1] * y + row[2] * z + row[3] for row in matrix)
                          for matrix in matrices])
        labels, misses, middles = [0] * len(self.vertices), [math.inf] * len(self.vertices), []
        while len(middles) < self.most_labels and max(misses) > CLOSE_ENOUGH:
            middles.append([blend(self.weights[misses.index(max(misses))], pose) for pose in poses])
            for i in everyone:
                miss = self._miss(i, middles[-1], moved, misses[i])
                if miss < misses[i]:
                    labels[i], misses[i] = len(middles) - 1, miss
        for _ in range(ROUNDS):
            groups = [[i for i in everyone if labels[i] == label] for label in sorted(set(labels))]
            middles = [[blend(self._middle(group), pose) for pose in poses] for group in groups]
            for label, group in enumerate(groups):
                for i in group:
                    labels[i] = label
            for i in everyone:
                best = self._miss(i, middles[labels[i]], moved)
                for label, blended in enumerate(middles):
                    miss = self._miss(i, blended, moved, best)
                    if miss < best:
                        labels[i], best = label, miss
        numbers = {label: at for at, label in enumerate(sorted(set(labels)))}
        return [numbers[label] for label in labels]

    def rig(self):
        """The 377 rig: for every label a pivot in its middle, a stretch, a turn and a move. The fades follow."""
        count = len(self.members)
        return (bytes([len(STEPS) * count + len(self.fades)]) + STEPS * count + bytes([FADE]) * len(self.fades)
                + b"".join(bytes([1, label]) * len(STEPS) for label in range(count))
                + b"".join(bytes([len(labels), *labels]) for _, labels in self.fades))

    def frame(self, pose, fades):
        """
        The 377 frame for a pose of the bones and the amounts of all fades: the number of steps, the flags of each, and
        their amounts.
        """
        pose = [flip(matrix) for matrix in pose]
        flags, amounts = bytearray(), bytearray()
        for members, pivot, shares in zip(self.members, self.pivots, self.shares):
            matrix = blend(shares, pose)
            sizes = stretch(matrix)
            hidden = min(sizes) < HIDDEN
            size = tuple(0 if hidden else round(FULL_SIZE * part) for part in sizes)
            turned = (0, 0, 0) if hidden else angles(nearest_turn(
                tuple((*(row[axis] / sizes[axis] for axis in range(3)), 0) for row in matrix)))
            wanted, made = [], []
            for i in members:
                matrix, (x, y, z) = blend(self.weights[i], pose), self.vertices[i]
                wanted.append(tuple(row[0] * x + row[1] * y + row[2] * z + row[3] for row in matrix))
                made.append(turn(self.vertices[i], pivot, size, turned))
            # What the turn leaves over also makes up for its rounding.
            move = tuple(round(sum(a[axis] - b[axis] for a, b in zip(wanted, made)) / len(members))
                         for axis in range(3))
            for a, b in zip(wanted, made):
                distance = math.dist(a, tuple(b[axis] + move[axis] for axis in range(3)))
                self.furthest = max(self.furthest, distance)
                self.total += distance
                self.measured += 1
            flags.append(0)
            for values, usual in (size, FULL_SIZE), (turned, 0), (move, 0):
                flags.append(sum(1 << axis for axis in range(3) if values[axis] != usual))
                for value in values:
                    if value != usual:
                        amounts += signed_smart(value)
        for fade in fades:
            flags.append(1 if fade else 0)
            if fade:
                amounts += signed_smart(fade)
        return bytes([len(flags)]) + bytes(flags) + bytes(amounts)

    def bake(self, motion, rig, start, end):
        """The frames of an animation and the cycles that each one stays."""
        cycles = max(FRAME_CYCLES, math.ceil((end - start) / MOST_FRAMES))
        times = range(start, end, cycles)
        frames = [self.frame(motion.pose(rig, time), [motion.fade(step, time) for step, _ in self.fades])
                  for time in times]
        return frames, [min(cycles, end - time) for time in times]


def signed_smart(value):
    if -64 <= value < 64:
        return bytes([value + 64])
    if not -16384 <= value < 16384:
        raise ValueError(f"{value} does not fit into a frame")
    return (value + 0xc000).to_bytes(2, "big")
