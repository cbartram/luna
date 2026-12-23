"""Rewrites newer models in the layout of the 377 cache."""
from types import SimpleNamespace

from cache_files import u16

CLASSIC_TEXTURES = 50
# Textures that the client has with another picture under the same number. The first two are plain blue.
OTHER_PICTURES = {10, 42, 45}
MAX_TEXTURE_TRIANGLES = 64
HIGHEST_PRIORITY = 11


def _signed_smart(data, at):
    if data[at] < 128:
        return data[at] - 64, at + 1
    return u16(data, at) - 49152, at + 2


def _corners(data, types, indices, faces):
    """The three vertices of every face."""
    result = []
    a = b = c = last = 0
    for face in range(faces):
        kind = data[types + face]
        if kind == 1:
            step, indices = _signed_smart(data, indices)
            a = step + last
            step, indices = _signed_smart(data, indices)
            last = b = step + a
        elif kind == 2:
            b = c
        elif kind == 3:
            a = c
        elif kind == 4:
            a, b = b, a
        else:
            raise ValueError(f"unknown kind of face {kind}")
        step, indices = _signed_smart(data, indices)
        last = c = step + last
        result.append((a, b, c))
    return result


def _layout(data):
    """The numbers at the end of a model of any newer layout, and where each of its parts starts."""
    layout = data[-1] if data[-2] == 0xff else None
    if layout not in (0xff, 0xfe, 0xfd):
        layout = None
    separate = layout in (0xff, 0xfd)
    weights = layout in (0xfe, 0xfd)
    footer = len(data) - {None: 18, 0xff: 23, 0xfe: 23, 0xfd: 26}[layout]
    vertices, faces, triangles = u16(data, footer), u16(data, footer + 2), data[footer + 4]
    has_kinds, priority, has_alpha, has_labels = (data[footer + 5] == 1, data[footer + 6], data[footer + 7] == 1,
                                                  data[footer + 8] == 1)
    has_textures = separate and data[footer + 9] == 1
    at = footer + (10 if separate else 9)
    has_vertex_labels = data[at] == 1
    at += 2 if weights else 1
    size_x, size_y, size_z, size_indices = (u16(data, at + 2 * i) for i in range(4))
    at += 8
    size_texture_faces = 0
    if separate:
        size_texture_faces = u16(data, at)
        at += 2
    size_labels = u16(data, at) if weights else vertices if has_vertex_labels else 0

    position = 0

    def block(size):
        nonlocal position
        start = position
        position += size
        return start

    faces_if = lambda present: faces if present else 0
    if separate:
        triangle_kinds = block(triangles)
        flags = block(vertices)
        kinds = block(faces_if(has_kinds))
        types = block(faces)
        priorities = block(faces_if(priority == 255))
        labels = block(faces_if(has_labels))
        vertex_labels = block(size_labels)
        alpha = block(faces_if(has_alpha))
        indices = block(size_indices)
        textures = block(faces_if(has_textures) * 2)
        texture_faces = block(size_texture_faces)
        colours = block(faces * 2)
        x, y, z = block(size_x), block(size_y), block(size_z)
        mappings = position
    else:
        flags = block(vertices)
        types = block(faces)
        priorities = block(faces_if(priority == 255))
        labels = block(faces_if(has_labels))
        kinds = block(faces_if(has_kinds))
        vertex_labels = block(size_labels)
        alpha = block(faces_if(has_alpha))
        indices = block(size_indices)
        colours = block(faces * 2)
        mappings = block(triangles * 6)
        x, y, z = block(size_x), block(size_y), block(size_z)
    if position > len(data):
        raise ValueError("model is cut short")
    return SimpleNamespace(**{name: value for name, value in locals().items() if not callable(value)})


def skin(data):
    """The vertices of a model, and the bones that each hangs on with their shares. None if it has no bones."""
    part = _layout(data)
    if not part.weights or data[len(data) - (26 if part.separate else 23) + (11 if part.separate else 10)] != 1:
        return None
    at, vertices, vertex = [part.x, part.y, part.z], [], [0, 0, 0]
    for flags in data[part.flags:part.flags + part.vertices]:
        for axis in range(3):
            if flags >> axis & 1:
                step, at[axis] = _signed_smart(data, at[axis])
                vertex[axis] += step
        vertices.append(tuple(vertex))
    bones, at = [], part.vertex_labels + (part.vertices if part.has_vertex_labels else 0)
    for _ in vertices:
        end = at + 1 + 2 * data[at]
        whole = sum(data[at + 2:end:2])
        bones.append([(bone, share / whole) for bone, share in zip(data[at + 1:end:2], data[at + 2:end:2]) if share])
        at = end
    return vertices, bones


def has_texture(texture):
    """Whether the 377 client shows the same picture for a texture."""
    return texture < CLASSIC_TEXTURES and texture not in OTHER_PICTURES


def textures_of(data):
    """The textures on the faces of a model."""
    part = _layout(data)
    if part.separate:
        return {u16(data, part.textures + face * 2) - 1 for face in range(part.faces)} - {-1} if part.has_textures else set()
    return {u16(data, part.colours + face * 2) for face in range(part.faces)
            if data[part.kinds + face] & 2} if part.has_kinds else set()


def convert(data, texture_colours, new_labels=None, swaps=()):
    """
    Converts a model of any newer layout.

    A face with a texture the 377 client does not have gets the average colour of that texture instead.

    :param new_labels: a label for every vertex in place of its own, which its animations are made for.
    :param swaps: pairs of a texture and the one to show in its place.
    """
    part, swaps = _layout(data), dict(swaps)
    vertices, faces, triangles, separate = part.vertices, part.faces, part.triangles, part.separate
    has_kinds, has_alpha, has_labels, has_textures = part.has_kinds, part.has_alpha, part.has_labels, part.has_textures
    has_vertex_labels, priority, size_texture_faces = part.has_vertex_labels, part.priority, part.size_texture_faces
    flags, types, priorities, labels, kinds = part.flags, part.types, part.priorities, part.labels, part.kinds
    vertex_labels, alpha, indices, colours, mappings = (part.vertex_labels, part.alpha, part.indices, part.colours,
                                                        part.mappings)
    x, y, z, size_x, size_y, size_z, size_indices = (part.x, part.y, part.z, part.size_x, part.size_y, part.size_z,
                                                     part.size_indices)
    if separate:
        triangle_kinds, textures, texture_faces = part.triangle_kinds, part.textures, part.texture_faces

    out_kinds = bytearray(faces)
    out_alpha = bytearray(data[alpha:alpha + faces]) if has_alpha else bytearray(faces)
    out_colours = bytearray(data[colours:colours + faces * 2])
    used = []

    def paint(face, colour):
        out_colours[face * 2:face * 2 + 2] = colour.to_bytes(2, "big")

    def texture_face(face, kind, texture, corners):
        if corners not in used and len(used) < MAX_TEXTURE_TRIANGLES:
            used.append(corners)
        if not has_texture(texture) or corners not in used:
            out_kinds[face] = kind & 1
            paint(face, texture_colours[texture])
        else:
            out_kinds[face] = used.index(corners) << 2 | 2 | kind & 1
            paint(face, texture)

    stored = lambda at: (u16(data, at), u16(data, at + 2), u16(data, at + 4))
    if separate:
        own_corners = None
        plain = [i for i in range(triangles) if data[triangle_kinds + i] == 0]
        next_texture_face = 0
        for face in range(faces):
            kind = data[kinds + face] if has_kinds else 0
            texture = u16(data, textures + face * 2) - 1 if has_textures else -1
            texture = swaps.get(texture, texture)
            triangle = -1
            if texture >= 0 and next_texture_face < size_texture_faces:
                triangle = data[texture_faces + next_texture_face] - 1
                next_texture_face += 1
            if kind == 2 or kind == 3 and texture >= 0:
                out_alpha[face] = 255
            elif texture >= 0 and not has_texture(texture):
                out_kinds[face] = kind
                paint(face, texture_colours[texture])
            elif texture >= 0:
                if triangle in plain:
                    corners = stored(mappings + plain.index(triangle) * 6)
                else:
                    own_corners = own_corners or _corners(data, types, indices, faces)
                    corners = own_corners[face]
                texture_face(face, kind, texture, corners)
            elif kind == 3:
                out_kinds[face] = 1
                paint(face, 0)
            else:
                out_kinds[face] = kind
    elif has_kinds:
        for face in range(faces):
            kind = data[kinds + face]
            if kind & 2:
                texture = u16(data, colours + face * 2)
                texture = swaps.get(texture, texture)
                if not has_texture(texture):
                    out_kinds[face] = kind & 1
                    paint(face, texture_colours[texture])
                else:
                    texture_face(face, kind, texture, stored(mappings + (kind >> 2) * 6))
            else:
                out_kinds[face] = kind

    # The animations of a model with new labels may fade faces that can be seen in full at rest.
    write_kinds, write_alpha = any(out_kinds), any(out_alpha) or new_labels is not None
    copy = lambda start, size: data[start:start + size]
    out = bytearray(copy(flags, vertices) + copy(types, faces))
    if priority == 255:
        out += bytes(min(value, HIGHEST_PRIORITY) for value in copy(priorities, faces))
    if has_labels:
        out += copy(labels, faces)
    if write_kinds:
        out += out_kinds
    if new_labels is not None:
        out += new_labels
    elif has_vertex_labels:
        out += copy(vertex_labels, vertices)
    if write_alpha:
        out += out_alpha
    out += copy(indices, size_indices) + out_colours
    for corners in used:
        for vertex in corners:
            out += vertex.to_bytes(2, "big")
    out += copy(x, size_x) + copy(y, size_y) + copy(z, size_z)
    out += vertices.to_bytes(2, "big") + faces.to_bytes(2, "big")
    out += bytes([len(used), write_kinds, priority if priority == 255 else min(priority, HIGHEST_PRIORITY), write_alpha,
                  has_labels, has_vertex_labels or new_labels is not None])
    for size in (size_x, size_y, size_z, size_indices):
        out += size.to_bytes(2, "big")
    return bytes(out), vertices, faces
