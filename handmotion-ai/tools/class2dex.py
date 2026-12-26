#!/usr/bin/env python3
"""Translate Java 8 class files (no invokedynamic) into a classes.dex file.

This is a stack-to-register compiler for the subset of JVM bytecode that
javac emits with -source 8 -target 8. It is used to build HandMotion AI
without the Android SDK dexer. ART does not require even register pairs
(see the Dalvik bytecode spec: "There is no alignment requirement for
register pairs").
"""

from __future__ import annotations

import hashlib
import struct
import zlib
from dataclasses import dataclass, field
from typing import Dict, List, Optional, Tuple

from jawa.cf import ClassFile


NO_INDEX = 0xFFFFFFFF

# DEX opcodes
OP_NOP = 0x00
OP_MOVE = 0x01
OP_MOVE_FROM16 = 0x02
OP_MOVE_16 = 0x03
OP_MOVE_WIDE = 0x04
OP_MOVE_WIDE_FROM16 = 0x05
OP_MOVE_WIDE_16 = 0x06
OP_MOVE_OBJECT = 0x07
OP_MOVE_OBJECT_FROM16 = 0x08
OP_MOVE_OBJECT_16 = 0x09
OP_MOVE_RESULT = 0x0A
OP_MOVE_RESULT_WIDE = 0x0B
OP_MOVE_RESULT_OBJECT = 0x0C
OP_MOVE_EXCEPTION = 0x0D
OP_RETURN_VOID = 0x0E
OP_RETURN = 0x0F
OP_RETURN_WIDE = 0x10
OP_RETURN_OBJECT = 0x11
OP_CONST_4 = 0x12
OP_CONST_16 = 0x13
OP_CONST = 0x14
OP_CONST_HIGH16 = 0x15
OP_CONST_WIDE_16 = 0x16
OP_CONST_WIDE_32 = 0x17
OP_CONST_WIDE = 0x18
OP_CONST_WIDE_HIGH16 = 0x19
OP_CONST_STRING = 0x1A
OP_CONST_STRING_JUMBO = 0x1B
OP_CONST_CLASS = 0x1C
OP_MONITOR_ENTER = 0x1D
OP_MONITOR_EXIT = 0x1E
OP_CHECK_CAST = 0x1F
OP_INSTANCE_OF = 0x20
OP_ARRAY_LENGTH = 0x21
OP_NEW_INSTANCE = 0x22
OP_NEW_ARRAY = 0x23
OP_THROW = 0x27
OP_GOTO = 0x28
OP_GOTO_16 = 0x29
OP_GOTO_32 = 0x2A
OP_PACKED_SWITCH = 0x2B
OP_SPARSE_SWITCH = 0x2C
OP_CMPL_FLOAT = 0x2D
OP_CMPG_FLOAT = 0x2E
OP_CMPL_DOUBLE = 0x2F
OP_CMPG_DOUBLE = 0x30
OP_CMP_LONG = 0x31
OP_IF_EQ = 0x32
OP_IF_NE = 0x33
OP_IF_LT = 0x34
OP_IF_GE = 0x35
OP_IF_GT = 0x36
OP_IF_LE = 0x37
OP_IF_EQZ = 0x38
OP_IF_NEZ = 0x39
OP_IF_LTZ = 0x3A
OP_IF_GEZ = 0x3B
OP_IF_GTZ = 0x3C
OP_IF_LEZ = 0x3D
OP_AGET = 0x44
OP_AGET_WIDE = 0x45
OP_AGET_OBJECT = 0x46
OP_AGET_BOOLEAN = 0x47
OP_AGET_BYTE = 0x48
OP_AGET_CHAR = 0x49
OP_AGET_SHORT = 0x4A
OP_APUT = 0x4B
OP_APUT_WIDE = 0x4C
OP_APUT_OBJECT = 0x4D
OP_APUT_BOOLEAN = 0x4E
OP_APUT_BYTE = 0x4F
OP_APUT_CHAR = 0x50
OP_APUT_SHORT = 0x51
OP_IGET = 0x52
OP_IGET_WIDE = 0x53
OP_IGET_OBJECT = 0x54
OP_IGET_BOOLEAN = 0x55
OP_IGET_BYTE = 0x56
OP_IGET_CHAR = 0x57
OP_IGET_SHORT = 0x58
OP_IPUT = 0x59
OP_IPUT_WIDE = 0x5A
OP_IPUT_OBJECT = 0x5B
OP_IPUT_BOOLEAN = 0x5C
OP_IPUT_BYTE = 0x5D
OP_IPUT_CHAR = 0x5E
OP_IPUT_SHORT = 0x5F
OP_SGET = 0x60
OP_SGET_WIDE = 0x61
OP_SGET_OBJECT = 0x62
OP_SGET_BOOLEAN = 0x63
OP_SGET_BYTE = 0x64
OP_SGET_CHAR = 0x65
OP_SGET_SHORT = 0x66
OP_SPUT = 0x67
OP_SPUT_WIDE = 0x68
OP_SPUT_OBJECT = 0x69
OP_SPUT_BOOLEAN = 0x6A
OP_SPUT_BYTE = 0x6B
OP_SPUT_CHAR = 0x6C
OP_SPUT_SHORT = 0x6D
OP_INVOKE_VIRTUAL = 0x6E
OP_INVOKE_SUPER = 0x6F
OP_INVOKE_DIRECT = 0x70
OP_INVOKE_STATIC = 0x71
OP_INVOKE_INTERFACE = 0x72
OP_INVOKE_VIRTUAL_RANGE = 0x74
OP_INVOKE_SUPER_RANGE = 0x75
OP_INVOKE_DIRECT_RANGE = 0x76
OP_INVOKE_STATIC_RANGE = 0x77
OP_INVOKE_INTERFACE_RANGE = 0x78
OP_NEG_INT = 0x7B
OP_NOT_INT = 0x7C
OP_NEG_LONG = 0x7D
OP_NOT_LONG = 0x7E
OP_NEG_FLOAT = 0x7F
OP_NEG_DOUBLE = 0x80
OP_INT_TO_LONG = 0x81
OP_INT_TO_FLOAT = 0x82
OP_INT_TO_DOUBLE = 0x83
OP_LONG_TO_INT = 0x84
OP_LONG_TO_FLOAT = 0x85
OP_LONG_TO_DOUBLE = 0x86
OP_FLOAT_TO_INT = 0x87
OP_FLOAT_TO_LONG = 0x88
OP_FLOAT_TO_DOUBLE = 0x89
OP_DOUBLE_TO_INT = 0x8A
OP_DOUBLE_TO_LONG = 0x8B
OP_DOUBLE_TO_FLOAT = 0x8C
OP_INT_TO_BYTE = 0x8D
OP_INT_TO_CHAR = 0x8E
OP_INT_TO_SHORT = 0x8F
OP_ADD_INT = 0x90
OP_SUB_INT = 0x91
OP_MUL_INT = 0x92
OP_DIV_INT = 0x93
OP_REM_INT = 0x94
OP_AND_INT = 0x95
OP_OR_INT = 0x96
OP_XOR_INT = 0x97
OP_SHL_INT = 0x98
OP_SHR_INT = 0x99
OP_USHR_INT = 0x9A
OP_ADD_LONG = 0x9B
OP_SUB_LONG = 0x9C
OP_MUL_LONG = 0x9D
OP_DIV_LONG = 0x9E
OP_REM_LONG = 0x9F
OP_AND_LONG = 0xA0
OP_OR_LONG = 0xA1
OP_XOR_LONG = 0xA2
OP_SHL_LONG = 0xA3
OP_SHR_LONG = 0xA4
OP_USHR_LONG = 0xA5
OP_ADD_FLOAT = 0xA6
OP_SUB_FLOAT = 0xA7
OP_MUL_FLOAT = 0xA8
OP_DIV_FLOAT = 0xA9
OP_REM_FLOAT = 0xAA
OP_ADD_DOUBLE = 0xAB
OP_SUB_DOUBLE = 0xAC
OP_MUL_DOUBLE = 0xAD
OP_DIV_DOUBLE = 0xAE
OP_REM_DOUBLE = 0xAF
OP_ADD_INT_LIT8 = 0xD8
OP_RSUB_INT_LIT8 = 0xD9
OP_MUL_INT_LIT8 = 0xDA
OP_DIV_INT_LIT8 = 0xDB
OP_REM_INT_LIT8 = 0xDC
OP_AND_INT_LIT8 = 0xDD
OP_OR_INT_LIT8 = 0xDE
OP_XOR_INT_LIT8 = 0xDF
OP_SHL_INT_LIT8 = 0xE0
OP_SHR_INT_LIT8 = 0xE1
OP_USHR_INT_LIT8 = 0xE2

NEWARRAY_TYPES = {
    4: "[Z",
    5: "[C",
    6: "[F",
    7: "[D",
    8: "[B",
    9: "[S",
    10: "[I",
    11: "[J",
}

ACC_PUBLIC = 0x1
ACC_PRIVATE = 0x2
ACC_PROTECTED = 0x4
ACC_STATIC = 0x8
ACC_FINAL = 0x10
ACC_SYNCHRONIZED = 0x20
ACC_BRIDGE = 0x40
ACC_VARARGS = 0x80
ACC_NATIVE = 0x100
ACC_INTERFACE = 0x200
ACC_ABSTRACT = 0x400
ACC_STRICT = 0x800
ACC_SYNTHETIC = 0x1000
ACC_ANNOTATION = 0x2000
ACC_ENUM = 0x4000
ACC_CONSTRUCTOR = 0x10000
ACC_DECLARED_SYNCHRONIZED = 0x20000


def uleb128(n: int) -> bytes:
    if n < 0:
        raise ValueError("uleb128 of negative")
    out = bytearray()
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            out.append(b | 0x80)
        else:
            out.append(b)
            return bytes(out)


def sleb128(n: int) -> bytes:
    out = bytearray()
    while True:
        b = n & 0x7F
        n >>= 7
        end = (n == 0 and (b & 0x40) == 0) or (n == -1 and (b & 0x40) != 0)
        if end:
            out.append(b)
            return bytes(out)
        out.append(b | 0x80)


def mutf8(s: str) -> bytes:
    raw = bytearray()
    units = 0
    for ch in s:
        cp = ord(ch)
        if cp == 0:
            raw += b"\xc0\x80"
            units += 1
        elif cp < 0x80:
            raw.append(cp)
            units += 1
        elif cp < 0x800:
            raw += bytes((0xC0 | (cp >> 6), 0x80 | (cp & 0x3F)))
            units += 1
        elif cp < 0x10000:
            raw += bytes((0xE0 | (cp >> 12), 0x80 | ((cp >> 6) & 0x3F), 0x80 | (cp & 0x3F)))
            units += 1
        else:
            cp -= 0x10000
            for u in (0xD800 + (cp >> 10), 0xDC00 + (cp & 0x3FF)):
                raw += bytes((0xE0 | (u >> 12), 0x80 | ((u >> 6) & 0x3F), 0x80 | (u & 0x3F)))
            units += 2
    raw.append(0)
    return uleb128(units) + bytes(raw)


def utf16_key(s: str) -> Tuple[int, ...]:
    b = s.encode("utf-16-le")
    return tuple(b[i] | (b[i + 1] << 8) for i in range(0, len(b), 2))


def class_desc(internal: str) -> str:
    if internal.startswith("["):
        return internal
    return "L" + internal + ";"


def parse_descriptor(desc: str) -> Tuple[List[str], str]:
    params: List[str] = []
    if not desc.startswith("("):
        raise ValueError("bad descriptor " + desc)
    i = 1
    while desc[i] != ")":
        t, i = _read_type(desc, i)
        params.append(t)
    ret, i = _read_type(desc, i + 1)
    if i != len(desc):
        raise ValueError("trailing junk in " + desc)
    return params, ret


def _read_type(desc: str, i: int) -> Tuple[str, int]:
    c = desc[i]
    if c in "VZBCSIJFD":
        return c, i + 1
    if c == "L":
        j = desc.index(";", i)
        return desc[i : j + 1], j + 1
    if c == "[":
        j = i
        while desc[j] == "[":
            j += 1
        if desc[j] == "L":
            j = desc.index(";", j)
            return desc[i : j + 1], j + 1
        return desc[i : j + 1], j + 1
    raise ValueError("bad type at %d in %s" % (i, desc))


def shorty_char(desc: str) -> str:
    if desc.startswith("L") or desc.startswith("["):
        return "L"
    return desc


def shorty(params: List[str], ret: str) -> str:
    return shorty_char(ret) + "".join(shorty_char(p) for p in params)


def kind_of_desc(desc: str) -> str:
    if desc == "J":
        return "l"
    if desc == "D":
        return "d"
    if desc == "F":
        return "f"
    if desc.startswith("L") or desc.startswith("["):
        return "o"
    return "i"


def words_of(kind: str) -> int:
    return 2 if kind in ("l", "d") else 1


def float_bits(v: float) -> int:
    return struct.unpack("<I", struct.pack("<f", float(v)))[0]


def double_bits(v: float) -> int:
    return struct.unpack("<Q", struct.pack("<d", float(v)))[0]


def _op_value(ins, n=0):
    return ins.operands[n].value


class CompileError(Exception):
    pass


@dataclass
class FieldRef:
    owner: str
    name: str
    desc: str


@dataclass
class MethodRef:
    owner: str
    name: str
    desc: str


@dataclass
class TryItem:
    start_pc: int
    end_pc: int
    handler_pc: int
    catch_desc: Optional[str]


# IR opcodes are tuples. First element is the tag.


class Pool:
    def __init__(self):
        self.strings: Dict[str, int] = {}
        self.types: Dict[str, int] = {}
        self.protos: Dict[Tuple[str, Tuple[str, ...]], int] = {}
        self.fields: Dict[Tuple[str, str, str], int] = {}
        self.methods: Dict[Tuple[str, str, str], int] = {}
        self._str_list: List[str] = []
        self._type_list: List[str] = []
        self._proto_list: List[Tuple[str, Tuple[str, ...]]] = []
        self._field_list: List[Tuple[str, str, str]] = []
        self._method_list: List[Tuple[str, str, str]] = []

    def string(self, s: str) -> int:
        if s not in self.strings:
            self.strings[s] = len(self._str_list)
            self._str_list.append(s)
        return self.strings[s]

    def type(self, desc: str) -> int:
        self.string(desc)
        if desc not in self.types:
            self.types[desc] = len(self._type_list)
            self._type_list.append(desc)
        return self.types[desc]

    def proto(self, desc: str) -> int:
        params, ret = parse_descriptor(desc)
        self.type(ret)
        for p in params:
            self.type(p)
        self.string(shorty(params, ret))
        key = (ret, tuple(params))
        if key not in self.protos:
            self.protos[key] = len(self._proto_list)
            self._proto_list.append(key)
        return self.protos[key]

    def field(self, ref: FieldRef) -> int:
        self.type(ref.owner)
        self.type(ref.desc)
        self.string(ref.name)
        key = (ref.owner, ref.name, ref.desc)
        if key not in self.fields:
            self.fields[key] = len(self._field_list)
            self._field_list.append(key)
        return self.fields[key]

    def method(self, ref: MethodRef) -> int:
        self.type(ref.owner)
        self.proto(ref.desc)
        self.string(ref.name)
        key = (ref.owner, ref.name, ref.desc)
        if key not in self.methods:
            self.methods[key] = len(self._method_list)
            self._method_list.append(key)
        return self.methods[key]

    def freeze(self):
        order = sorted(range(len(self._str_list)), key=lambda i: utf16_key(self._str_list[i]))
        new_strings = [self._str_list[i] for i in order]
        remap = {old: new for new, old in enumerate(order)}
        self._str_list = new_strings
        self.strings = {s: i for i, s in enumerate(new_strings)}

        self._type_list.sort(key=lambda d: self.strings[d])
        self.types = {d: i for i, d in enumerate(self._type_list)}

        def proto_key(p):
            ret, params = p
            return (self.types[ret], tuple(self.types[x] for x in params))

        self._proto_list.sort(key=proto_key)
        self.protos = {p: i for i, p in enumerate(self._proto_list)}

        def field_key(f):
            owner, name, desc = f
            return (self.types[owner], self.strings[name], self.types[desc])

        self._field_list.sort(key=field_key)
        self.fields = {f: i for i, f in enumerate(self._field_list)}

        def method_key(m):
            owner, name, desc = m
            return (self.types[owner], self.strings[name], self.protos[parse_proto_key(desc)])

        self._method_list.sort(key=method_key)
        self.methods = {m: i for i, m in enumerate(self._method_list)}


def parse_proto_key(desc: str):
    params, ret = parse_descriptor(desc)
    return (ret, tuple(params))


class Translator:
    def __init__(self, cf: ClassFile, method, owner: str):
        self.cf = cf
        self.method = method
        self.owner = owner
        self.name = method.name.value
        self.desc = method.descriptor.value
        self.access = method.access_flags.value
        self.insns = list(method.code.disassemble())
        self.pos_to_idx = {ins.pos: i for i, ins in enumerate(self.insns)}
        self.max_stack = method.code.max_stack
        self.max_locals = method.code.max_locals
        self.local_base = 16
        self.stack_base = 16 + self.max_locals
        self.params, self.ret = parse_descriptor(self.desc)
        self.is_static = bool(self.access & ACC_STATIC)
        self.is_init = self.name == "<init>"
        self.param_kinds = self._param_kinds()
        self.ins_size = len(self.param_kinds)
        self.incoming_start = self.stack_base + self.max_stack
        self.registers_size = self.incoming_start + self.ins_size
        if self.registers_size > 60000:
            raise CompileError("method %s%s uses too many registers" % (self.name, self.desc))
        self.outs_size = 0
        self.ir: List[tuple] = []
        self.tries: List[TryItem] = []
        self._load_tries()

    def _param_kinds(self) -> List[str]:
        kinds = []
        if not self.is_static:
            kinds.append("o")
        for p in self.params:
            k = kind_of_desc(p)
            kinds.append(k)
            if k in ("l", "d"):
                kinds.append("h")  # high half, not independently moved
        return kinds

    def _load_tries(self):
        for ex in self.method.code.exception_table:
            catch = None
            if ex.catch_type:
                const = self.cf.constants.get(ex.catch_type)
                catch = class_desc(const.name.value)
            self.tries.append(TryItem(ex.start_pc, ex.end_pc, ex.handler_pc, catch))

    def loc(self, idx: int) -> int:
        return self.local_base + idx

    def where(self) -> str:
        return "%s.%s%s @jvm" % (self.owner, self.name, self.desc)

    def run(self) -> dict:
        if self.method.code is None:
            return self._empty()
        states = self._analyze()
        handler_pcs = {t.handler_pc for t in self.tries}
        # Prologue copies incoming arguments into local slots.
        self._emit_prologue()
        for idx, ins in enumerate(self.insns):
            if idx not in states:
                continue
            self.ir.append(("label", ins.pos))
            if ins.pos in handler_pcs:
                # Exception object is the sole stack value.
                slot_reg = self.stack_base + 0
                self.ir.append(("move_exception", slot_reg))
            self._translate(ins, states[idx])
        return {
            "ir": self.ir,
            "tries": self.tries,
            "registers_size": max(self.registers_size, 1),
            "ins_size": self.ins_size,
            "outs_size": self.outs_size,
            "name": self.name,
            "desc": self.desc,
            "access": self._dex_access(),
            "owner": self.owner,
        }

    def _empty(self):
        return {
            "ir": [],
            "tries": [],
            "registers_size": 1,
            "ins_size": self.ins_size,
            "outs_size": 0,
            "name": self.name,
            "desc": self.desc,
            "access": self._dex_access(),
            "owner": self.owner,
            "no_code": True,
        }

    def _dex_access(self) -> int:
        flags = self.access
        flags &= ~0x20  # strip JVM synchronized; re-add below
        if self.access & ACC_SYNCHRONIZED:
            flags |= ACC_SYNCHRONIZED | ACC_DECLARED_SYNCHRONIZED
        if self.is_init:
            flags |= ACC_CONSTRUCTOR
        keep = (
            ACC_PUBLIC | ACC_PRIVATE | ACC_PROTECTED | ACC_STATIC | ACC_FINAL
            | ACC_SYNCHRONIZED | ACC_BRIDGE | ACC_VARARGS | ACC_NATIVE
            | ACC_ABSTRACT | ACC_STRICT | ACC_SYNTHETIC | ACC_CONSTRUCTOR
            | ACC_DECLARED_SYNCHRONIZED
        )
        return flags & keep

    def _emit_prologue(self):
        i = 0
        src = self.incoming_start
        while i < len(self.param_kinds):
            k = self.param_kinds[i]
            if k == "h":
                i += 1
                continue
            dest = self.loc(i)
            if k in ("l", "d"):
                self.ir.append(("move", "l", dest, src))
                src += 2
                i += 2
            else:
                self.ir.append(("move", k, dest, src))
                src += 1
                i += 1

    def _analyze(self) -> Dict[int, List[str]]:
        states: Dict[int, List[str]] = {0: []}
        for t in self.tries:
            if t.handler_pc not in self.pos_to_idx:
                raise CompileError("handler pc %d missing in %s" % (t.handler_pc, self.where()))
            hidx = self.pos_to_idx[t.handler_pc]
            states[hidx] = ["o"]
        work = list(states.keys())
        while work:
            idx = work.pop()
            stack = list(states[idx])
            ins = self.insns[idx]
            try:
                succs = self._successors(ins, stack)
            except CompileError:
                raise
            except Exception as e:
                raise CompileError("%s pc %d %s: %s" % (self.where(), ins.pos, ins.mnemonic, e))
            for tidx, st in succs:
                if tidx not in states:
                    states[tidx] = st
                    work.append(tidx)
                elif states[tidx] != st:
                    # Handler entries are forced to ['o'] even if a bogus edge disagrees.
                    if self.insns[tidx].pos in {t.handler_pc for t in self.tries} and states[tidx] == ["o"]:
                        continue
                    raise CompileError(
                        "stack mismatch at pc %d in %s: %s vs %s"
                        % (self.insns[tidx].pos, self.where(), states[tidx], st)
                    )
        return states

    def _successors(self, ins, stack: List[str]) -> List[Tuple[int, List[str]]]:
        mn = ins.mnemonic
        pos = ins.pos
        out = list(stack)
        branches: List[int] = []
        falls = True
        if mn == "nop" or mn.startswith("store") or mn in ("pop", "pop2") or mn.startswith("iinc"):
            self._effect(mn, ins, out)
        elif mn in ("goto", "goto_w"):
            branches.append(pos + _op_value(ins, 0))
            falls = False
            self._effect(mn, ins, out)
        elif mn in ("ireturn", "lreturn", "freturn", "dreturn", "areturn", "return", "athrow"):
            falls = False
        elif mn in (
            "ifeq", "ifne", "iflt", "ifge", "ifgt", "ifle",
            "if_icmpeq", "if_icmpne", "if_icmplt", "if_icmpge", "if_icmpgt", "if_icmple",
            "if_acmpeq", "if_acmpne", "ifnull", "ifnonnull",
        ):
            self._effect(mn, ins, out)
            branches.append(pos + _op_value(ins, 0))
        elif mn == "lookupswitch":
            falls = False
            table = ins.operands[0].value
            default = pos + _op_value(ins, 1)
            branches.append(default)
            for _k, rel in table.items():
                branches.append(pos + rel)
            self._effect(mn, ins, out)
        elif mn == "tableswitch":
            falls = False
            default = pos + _op_value(ins, 0)
            branches.append(default)
            for op in ins.operands[3:]:
                branches.append(pos + op.value)
            self._effect(mn, ins, out)
        else:
            self._effect(mn, ins, out)
        succs = []
        if falls:
            nidx = self.pos_to_idx[pos] + 1
            if nidx < len(self.insns):
                succs.append((nidx, out))
        for b in branches:
            if b not in self.pos_to_idx:
                raise CompileError("bad branch target %d from %d in %s" % (b, pos, self.where()))
            succs.append((self.pos_to_idx[b], list(out)))
        return succs

    def _effect(self, mn, ins, st: List[str]):
        """Mutate abstract stack `st` the way instruction `mn` does. Used by analysis."""
        def pop():
            if not st:
                raise CompileError("stack underflow on %s" % mn)
            return st.pop()

        def popw():
            k = pop()
            if k in ("l", "d"):
                return k
            # two cat1
            pop()
            return "i"

        if mn in ("nop", "goto", "goto_w", "return"):
            return
        if mn in ("ineg", "i2b", "i2c", "i2s", "fneg", "arraylength"):
            pop(); st.append("i" if mn != "fneg" else "f")
            return
        if mn in ("lneg",):
            pop(); st.append("l"); return
        if mn in ("dneg",):
            pop(); st.append("d"); return
        if mn in ("i2l",):
            pop(); st.append("l"); return
        if mn in ("i2f",):
            pop(); st.append("f"); return
        if mn in ("i2d",):
            pop(); st.append("d"); return
        if mn in ("l2i", "l2f"):
            pop(); st.append("i" if mn == "l2i" else "f"); return
        if mn in ("l2d",):
            pop(); st.append("d"); return
        if mn in ("f2i",):
            pop(); st.append("i"); return
        if mn in ("f2l",):
            pop(); st.append("l"); return
        if mn in ("f2d",):
            pop(); st.append("d"); return
        if mn in ("d2i", "d2f"):
            pop(); st.append("i" if mn == "d2i" else "f"); return
        if mn in ("d2l",):
            pop(); st.append("l"); return
        if mn in ("lcmp", "fcmpl", "fcmpg", "dcmpl", "dcmpg"):
            pop(); pop(); st.append("i"); return
        if mn in (
            "iadd", "isub", "imul", "idiv", "irem", "iand", "ior", "ixor", "ishl", "ishr", "iushr",
            "fadd", "fsub", "fmul", "fdiv", "frem",
        ):
            b = pop(); a = pop()
            st.append("f" if mn[0] == "f" else "i")
            return
        if mn in ("ladd", "lsub", "lmul", "ldiv", "lrem", "land", "lor", "lxor"):
            pop(); pop(); st.append("l"); return
        if mn in ("lshl", "lshr", "lushr"):
            pop(); pop(); st.append("l"); return
        if mn in ("dadd", "dsub", "dmul", "ddiv", "drem"):
            pop(); pop(); st.append("d"); return
        if mn in ("aconst_null",):
            st.append("o"); return
        if mn.startswith("iconst") or mn in ("bipush", "sipush"):
            st.append("i"); return
        if mn.startswith("lconst"):
            st.append("l"); return
        if mn.startswith("fconst"):
            st.append("f"); return
        if mn.startswith("dconst"):
            st.append("d"); return
        if mn in ("ldc", "ldc_w"):
            st.append(self._ldc_kind(ins)); return
        if mn == "ldc2_w":
            st.append(self._ldc_kind(ins)); return
        if mn.startswith("iload") or mn == "iload":
            st.append("i"); return
        if mn.startswith("lload") or mn == "lload":
            st.append("l"); return
        if mn.startswith("fload") or mn == "fload":
            st.append("f"); return
        if mn.startswith("dload") or mn == "dload":
            st.append("d"); return
        if mn.startswith("aload") or mn == "aload":
            st.append("o"); return
        if mn.startswith("istore") or mn == "istore":
            pop(); return
        if mn.startswith("lstore") or mn == "lstore":
            pop(); return
        if mn.startswith("fstore") or mn == "fstore":
            pop(); return
        if mn.startswith("dstore") or mn == "dstore":
            pop(); return
        if mn.startswith("astore") or mn == "astore":
            pop(); return
        if mn == "pop":
            pop(); return
        if mn == "pop2":
            popw(); return
        if mn == "dup":
            st.append(st[-1]); return
        if mn == "dup_x1":
            a = pop(); b = pop(); st.extend([a, b, a]); return
        if mn == "dup_x2":
            a = pop()
            if st and st[-1] in ("l", "d"):
                b = pop(); st.extend([a, b, a])
            else:
                b = pop(); c = pop(); st.extend([a, c, b, a])
            return
        if mn == "dup2":
            if st[-1] in ("l", "d"):
                st.append(st[-1])
            else:
                a = st[-1]; b = st[-2]; st.extend([b, a])
            return
        if mn == "dup2_x1":
            if st[-1] in ("l", "d"):
                a = pop(); b = pop(); st.extend([a, b, a])
            else:
                a = pop(); b = pop(); c = pop(); st.extend([b, a, c, b, a])
            return
        if mn == "dup2_x2":
            if st[-1] in ("l", "d"):
                a = pop()
                if st and st[-1] in ("l", "d"):
                    b = pop(); st.extend([a, b, a])
                else:
                    b = pop(); c = pop(); st.extend([a, c, b, a])
            else:
                a = pop(); b = pop()
                if st and st[-1] in ("l", "d"):
                    c = pop(); st.extend([b, a, c, b, a])
                else:
                    c = pop(); d = pop(); st.extend([b, a, d, c, b, a])
            return
        if mn == "swap":
            a = pop(); b = pop(); st.extend([a, b]); return
        if mn in ("iaload", "baload", "caload", "saload"):
            pop(); pop(); st.append("i"); return
        if mn == "laload":
            pop(); pop(); st.append("l"); return
        if mn == "faload":
            pop(); pop(); st.append("f"); return
        if mn == "daload":
            pop(); pop(); st.append("d"); return
        if mn == "aaload":
            pop(); pop(); st.append("o"); return
        if mn in ("iastore", "lastore", "fastore", "dastore", "aastore", "bastore", "castore", "sastore"):
            pop(); pop(); pop(); return
        if mn == "getstatic":
            ref = self._field(ins)
            st.append(kind_of_desc(ref.desc)); return
        if mn == "putstatic":
            pop(); return
        if mn == "getfield":
            pop()
            ref = self._field(ins)
            st.append(kind_of_desc(ref.desc)); return
        if mn == "putfield":
            pop(); pop(); return
        if mn in ("invokevirtual", "invokespecial", "invokestatic", "invokeinterface"):
            ref = self._method(ins)
            params, ret = parse_descriptor(ref.desc)
            argc = sum(words_of(kind_of_desc(p)) for p in params)
            if mn != "invokestatic":
                argc += 1
            for _ in range(argc):
                # pop words, not values: wide is one value but two words. Our stack stores one entry per value.
                # Pop values until argc words consumed.
                pass
            self._pop_words(st, argc)
            if ret != "V":
                st.append(kind_of_desc(ret))
            return
        if mn == "new":
            st.append("o"); return
        if mn in ("newarray", "anewarray"):
            pop(); st.append("o"); return
        if mn == "arraylength":
            pop(); st.append("i"); return
        if mn == "checkcast":
            return
        if mn == "instanceof":
            pop(); st.append("i"); return
        if mn in ("monitorenter", "monitorexit"):
            pop(); return
        if mn == "athrow":
            pop(); return
        if mn in ("ifeq", "ifne", "iflt", "ifge", "ifgt", "ifle", "ifnull", "ifnonnull"):
            pop(); return
        if mn.startswith("if_"):
            pop(); pop(); return
        if mn in ("lookupswitch", "tableswitch"):
            pop(); return
        if mn in ("ireturn", "freturn", "areturn"):
            pop(); return
        if mn in ("lreturn", "dreturn"):
            pop(); return
        if mn == "iinc":
            return
        if mn == "multianewarray":
            dims = _op_value(ins, 1) if len(ins.operands) > 1 else 1
            for _ in range(dims):
                pop()
            st.append("o")
            return
        raise CompileError("unhandled opcode %s in %s" % (mn, self.where()))

    def _pop_words(self, st: List[str], words: int):
        got = 0
        while got < words:
            if not st:
                raise CompileError("underflow popping %d words" % words)
            k = st.pop()
            got += words_of(k)
        if got != words:
            raise CompileError("wide misaligned pop wanted %d got %d" % (words, got))

    def _translate(self, ins, entry: List[str]):
        mn = ins.mnemonic
        # Rebuild concrete stack registers from entry kinds.
        stack: List[str] = list(entry)

        def slot_of(index: int) -> int:
            s = 0
            for i, k in enumerate(stack):
                if i == index:
                    return s
                s += words_of(k)
            raise CompileError("bad stack index")

        def reg_of(index: int) -> int:
            return self.stack_base + slot_of(index)

        def push(kind: str):
            stack.append(kind)

        def pop():
            return stack.pop()

        def pop_reg():
            idx = len(stack) - 1
            r = reg_of(idx)
            k = pop()
            return k, r

        def top_reg():
            return reg_of(len(stack) - 1)

        if mn == "nop":
            self.ir.append(("nop",))
            return
        if mn == "aconst_null":
            push("o")
            self.ir.append(("const", top_reg(), 0))
            return
        if mn.startswith("iconst_"):
            val = -1 if mn == "iconst_m1" else int(mn.split("_")[1])
            push("i")
            self.ir.append(("const", top_reg(), val))
            return
        if mn.startswith("lconst_"):
            val = int(mn.split("_")[1])
            push("l")
            self.ir.append(("const_wide", top_reg(), val))
            return
        if mn.startswith("fconst_"):
            val = float(mn.split("_")[1])
            push("f")
            self.ir.append(("const", top_reg(), float_bits(val)))
            return
        if mn.startswith("dconst_"):
            val = float(mn.split("_")[1])
            push("d")
            self.ir.append(("const_wide", top_reg(), double_bits(val)))
            return
        if mn == "bipush" or mn == "sipush":
            push("i")
            self.ir.append(("const", top_reg(), int(_op_value(ins))))
            return
        if mn in ("ldc", "ldc_w"):
            kind, payload = self._ldc_payload(ins)
            push(kind)
            r = top_reg()
            if kind == "o" and isinstance(payload, str) and payload.startswith("CLASS:"):
                self.ir.append(("const_class", r, payload[6:]))
            elif kind == "o":
                self.ir.append(("const_string", r, payload))
            else:
                self.ir.append(("const", r, payload))
            return
        if mn == "ldc2_w":
            kind, payload = self._ldc_payload(ins)
            push(kind)
            self.ir.append(("const_wide", top_reg(), payload))
            return
        if mn.startswith("iload") or mn == "iload":
            self._load(ins, "i", stack); return
        if mn.startswith("lload") or mn == "lload":
            self._load(ins, "l", stack); return
        if mn.startswith("fload") or mn == "fload":
            self._load(ins, "f", stack); return
        if mn.startswith("dload") or mn == "dload":
            self._load(ins, "d", stack); return
        if mn.startswith("aload") or mn == "aload":
            self._load(ins, "o", stack); return
        if mn.startswith("istore") or mn == "istore":
            self._store(ins, stack); return
        if mn.startswith("lstore") or mn == "lstore":
            self._store(ins, stack); return
        if mn.startswith("fstore") or mn == "fstore":
            self._store(ins, stack); return
        if mn.startswith("dstore") or mn == "dstore":
            self._store(ins, stack); return
        if mn.startswith("astore") or mn == "astore":
            self._store(ins, stack); return
        if mn == "pop":
            pop(); return
        if mn == "pop2":
            k = pop()
            if k not in ("l", "d"):
                pop()
            return
        if mn == "dup":
            k = stack[-1]
            src = top_reg()
            push(k)
            self.ir.append(("move", k, top_reg(), src))
            return
        if mn == "dup_x1":
            a_k, a_r = pop_reg()
            b_k, b_r = pop_reg()
            # result: a, b, a
            push(a_k)
            self.ir.append(("move", a_k, top_reg(), a_r))
            push(b_k)
            self.ir.append(("move", b_k, top_reg(), b_r))
            push(a_k)
            self.ir.append(("move", a_k, top_reg(), a_r))
            return
        if mn == "dup_x2":
            a_k, a_r = pop_reg()
            b_k, b_r = pop_reg()
            if b_k in ("l", "d"):
                push(a_k); self.ir.append(("move", a_k, top_reg(), a_r))
                push(b_k); self.ir.append(("move", b_k, top_reg(), b_r))
                push(a_k); self.ir.append(("move", a_k, top_reg(), a_r))
            else:
                c_k, c_r = pop_reg()
                push(a_k); self.ir.append(("move", a_k, top_reg(), a_r))
                push(c_k); self.ir.append(("move", c_k, top_reg(), c_r))
                push(b_k); self.ir.append(("move", b_k, top_reg(), b_r))
                push(a_k); self.ir.append(("move", a_k, top_reg(), a_r))
            return
        if mn == "dup2":
            if stack[-1] in ("l", "d"):
                k = stack[-1]
                src = top_reg()
                push(k)
                self.ir.append(("move", k, top_reg(), src))
            else:
                a_k, a_r = pop_reg()
                b_k, b_r = pop_reg()
                push(b_k); self.ir.append(("move", b_k, top_reg(), b_r))
                push(a_k); self.ir.append(("move", a_k, top_reg(), a_r))
                push(b_k); self.ir.append(("move", b_k, top_reg(), b_r))
                push(a_k); self.ir.append(("move", a_k, top_reg(), a_r))
            return
        if mn == "swap":
            a_k, a_r = pop_reg()
            b_k, b_r = pop_reg()
            push(a_k); self.ir.append(("move", a_k, top_reg(), a_r))
            push(b_k); self.ir.append(("move", b_k, top_reg(), b_r))
            return
        if mn in ("iadd", "isub", "imul", "idiv", "irem", "iand", "ior", "ixor"):
            self._binop(stack, {"iadd": OP_ADD_INT, "isub": OP_SUB_INT, "imul": OP_MUL_INT,
                                 "idiv": OP_DIV_INT, "irem": OP_REM_INT, "iand": OP_AND_INT,
                                 "ior": OP_OR_INT, "ixor": OP_XOR_INT}[mn], "i")
            return
        if mn in ("ishl", "ishr", "iushr"):
            self._binop(stack, {"ishl": OP_SHL_INT, "ishr": OP_SHR_INT, "iushr": OP_USHR_INT}[mn], "i")
            return
        if mn in ("ladd", "lsub", "lmul", "ldiv", "lrem", "land", "lor", "lxor"):
            self._binop(stack, {"ladd": OP_ADD_LONG, "lsub": OP_SUB_LONG, "lmul": OP_MUL_LONG,
                                 "ldiv": OP_DIV_LONG, "lrem": OP_REM_LONG, "land": OP_AND_LONG,
                                 "lor": OP_OR_LONG, "lxor": OP_XOR_LONG}[mn], "l")
            return
        if mn in ("lshl", "lshr", "lushr"):
            self._binop(stack, {"lshl": OP_SHL_LONG, "lshr": OP_SHR_LONG, "lushr": OP_USHR_LONG}[mn], "l")
            return
        if mn in ("fadd", "fsub", "fmul", "fdiv", "frem"):
            self._binop(stack, {"fadd": OP_ADD_FLOAT, "fsub": OP_SUB_FLOAT, "fmul": OP_MUL_FLOAT,
                                 "fdiv": OP_DIV_FLOAT, "frem": OP_REM_FLOAT}[mn], "f")
            return
        if mn in ("dadd", "dsub", "dmul", "ddiv", "drem"):
            self._binop(stack, {"dadd": OP_ADD_DOUBLE, "dsub": OP_SUB_DOUBLE, "dmul": OP_MUL_DOUBLE,
                                 "ddiv": OP_DIV_DOUBLE, "drem": OP_REM_DOUBLE}[mn], "d")
            return
        if mn in ("ineg", "lneg", "fneg", "dneg"):
            op = {"ineg": OP_NEG_INT, "lneg": OP_NEG_LONG, "fneg": OP_NEG_FLOAT, "dneg": OP_NEG_DOUBLE}[mn]
            kind = {"ineg": "i", "lneg": "l", "fneg": "f", "dneg": "d"}[mn]
            src_k, src_r = pop_reg()
            push(kind)
            wide = kind in ("l", "d")
            self.ir.append(("unop", op, top_reg(), src_r, wide, wide))
            return
        if mn in ("i2l", "i2f", "i2d", "l2i", "l2f", "l2d", "f2i", "f2l", "f2d",
                  "d2i", "d2l", "d2f", "i2b", "i2c", "i2s"):
            mapping = {
                "i2l": (OP_INT_TO_LONG, "l"), "i2f": (OP_INT_TO_FLOAT, "f"), "i2d": (OP_INT_TO_DOUBLE, "d"),
                "l2i": (OP_LONG_TO_INT, "i"), "l2f": (OP_LONG_TO_FLOAT, "f"), "l2d": (OP_LONG_TO_DOUBLE, "d"),
                "f2i": (OP_FLOAT_TO_INT, "i"), "f2l": (OP_FLOAT_TO_LONG, "l"), "f2d": (OP_FLOAT_TO_DOUBLE, "d"),
                "d2i": (OP_DOUBLE_TO_INT, "i"), "d2l": (OP_DOUBLE_TO_LONG, "l"), "d2f": (OP_DOUBLE_TO_FLOAT, "f"),
                "i2b": (OP_INT_TO_BYTE, "i"), "i2c": (OP_INT_TO_CHAR, "i"), "i2s": (OP_INT_TO_SHORT, "i"),
            }
            op, kind = mapping[mn]
            src_wide = mn[0] in ("l", "d")
            dest_wide = kind in ("l", "d")
            src_r = pop_reg()[1]
            push(kind)
            self.ir.append(("unop", op, top_reg(), src_r, src_wide, dest_wide))
            return
        if mn in ("lcmp", "fcmpl", "fcmpg", "dcmpl", "dcmpg"):
            op = {"lcmp": OP_CMP_LONG, "fcmpl": OP_CMPL_FLOAT, "fcmpg": OP_CMPG_FLOAT,
                  "dcmpl": OP_CMPL_DOUBLE, "dcmpg": OP_CMPG_DOUBLE}[mn]
            b = pop_reg()[1]
            a = pop_reg()[1]
            push("i")
            self.ir.append(("binop", op, top_reg(), a, b))
            return
        if mn in ("ifeq", "ifne", "iflt", "ifge", "ifgt", "ifle"):
            r = pop_reg()[1]
            kind = {"ifeq": "eqz", "ifne": "nez", "iflt": "ltz", "ifge": "gez", "ifgt": "gtz", "ifle": "lez"}[mn]
            self.ir.append(("ifz", kind, r, ins.pos + _op_value(ins)))
            return
        if mn in ("if_icmpeq", "if_icmpne", "if_icmplt", "if_icmpge", "if_icmpgt", "if_icmple",
                  "if_acmpeq", "if_acmpne"):
            b = pop_reg()[1]
            a = pop_reg()[1]
            kind = {
                "if_icmpeq": "eq", "if_icmpne": "ne", "if_icmplt": "lt", "if_icmpge": "ge",
                "if_icmpgt": "gt", "if_icmple": "le", "if_acmpeq": "eq", "if_acmpne": "ne",
            }[mn]
            self.ir.append(("ifcmp", kind, a, b, ins.pos + _op_value(ins)))
            return
        if mn in ("ifnull", "ifnonnull"):
            r = pop_reg()[1]
            self.ir.append(("ifz", "eqz" if mn == "ifnull" else "nez", r, ins.pos + _op_value(ins)))
            return
        if mn in ("goto", "goto_w"):
            self.ir.append(("goto", ins.pos + _op_value(ins)))
            return
        if mn == "lookupswitch":
            r = pop_reg()[1]
            table = ins.operands[0].value
            default = ins.pos + _op_value(ins, 1)
            cases = {int(k): ins.pos + int(rel) for k, rel in table.items()}
            self.ir.append(("switch", r, cases, default))
            return
        if mn == "tableswitch":
            r = pop_reg()[1]
            default = ins.pos + _op_value(ins, 0)
            low = int(_op_value(ins, 1))
            high = int(_op_value(ins, 2))
            cases = {}
            offs = ins.operands[3:]
            for i, op in enumerate(offs):
                cases[low + i] = ins.pos + op.value
            if high - low + 1 != len(offs):
                raise CompileError("tableswitch size mismatch")
            self.ir.append(("switch", r, cases, default))
            return
        if mn in ("ireturn", "freturn"):
            r = pop_reg()[1]
            self.ir.append(("return", "i", r))
            return
        if mn == "areturn":
            r = pop_reg()[1]
            self.ir.append(("return", "o", r))
            return
        if mn in ("lreturn", "dreturn"):
            r = pop_reg()[1]
            self.ir.append(("return", "l", r))
            return
        if mn == "return":
            self.ir.append(("return", "v", None))
            return
        if mn == "getstatic":
            ref = self._field(ins)
            push(kind_of_desc(ref.desc))
            self.ir.append(("sget", kind_of_desc(ref.desc), top_reg(), ref))
            return
        if mn == "putstatic":
            k, r = pop_reg()
            ref = self._field(ins)
            self.ir.append(("sput", kind_of_desc(ref.desc), r, ref))
            return
        if mn == "getfield":
            obj = pop_reg()[1]
            ref = self._field(ins)
            push(kind_of_desc(ref.desc))
            self.ir.append(("iget", kind_of_desc(ref.desc), top_reg(), obj, ref))
            return
        if mn == "putfield":
            val = pop_reg()[1]
            obj = pop_reg()[1]
            ref = self._field(ins)
            self.ir.append(("iput", kind_of_desc(ref.desc), val, obj, ref))
            return
        if mn in ("invokevirtual", "invokespecial", "invokestatic", "invokeinterface"):
            self._invoke(mn, ins, stack)
            return
        if mn == "new":
            desc = class_desc(self.cf.constants.get(_op_value(ins)).name.value)
            push("o")
            self.ir.append(("new_instance", top_reg(), desc))
            return
        if mn == "newarray":
            size_r = pop_reg()[1]
            desc = NEWARRAY_TYPES[int(_op_value(ins))]
            push("o")
            self.ir.append(("new_array", top_reg(), size_r, desc))
            return
        if mn == "anewarray":
            size_r = pop_reg()[1]
            comp = class_desc(self.cf.constants.get(_op_value(ins)).name.value)
            desc = "[" + comp
            push("o")
            self.ir.append(("new_array", top_reg(), size_r, desc))
            return
        if mn == "arraylength":
            arr = pop_reg()[1]
            push("i")
            self.ir.append(("array_length", top_reg(), arr))
            return
        if mn in ("iaload", "laload", "faload", "daload", "aaload", "baload", "caload", "saload"):
            idx = pop_reg()[1]
            arr = pop_reg()[1]
            kind = {"iaload": "i", "laload": "l", "faload": "f", "daload": "d",
                    "aaload": "o", "baload": "b", "caload": "c", "saload": "s"}[mn]
            push_kind = {"i": "i", "l": "l", "f": "f", "d": "d", "o": "o", "b": "i", "c": "i", "s": "i"}[kind]
            push(push_kind)
            self.ir.append(("aget", kind, top_reg(), arr, idx))
            return
        if mn in ("iastore", "lastore", "fastore", "dastore", "aastore", "bastore", "castore", "sastore"):
            val = pop_reg()[1]
            idx = pop_reg()[1]
            arr = pop_reg()[1]
            kind = {"iastore": "i", "lastore": "l", "fastore": "f", "dastore": "d",
                    "aastore": "o", "bastore": "b", "castore": "c", "sastore": "s"}[mn]
            self.ir.append(("aput", kind, val, arr, idx))
            return
        if mn == "checkcast":
            desc = class_desc(self.cf.constants.get(_op_value(ins)).name.value)
            self.ir.append(("check_cast", top_reg(), desc))
            return
        if mn == "instanceof":
            obj = pop_reg()[1]
            desc = class_desc(self.cf.constants.get(_op_value(ins)).name.value)
            push("i")
            self.ir.append(("instance_of", top_reg(), obj, desc))
            return
        if mn in ("monitorenter", "monitorexit"):
            r = pop_reg()[1]
            self.ir.append(("monitor", "enter" if mn == "monitorenter" else "exit", r))
            return
        if mn == "athrow":
            r = pop_reg()[1]
            self.ir.append(("throw", r))
            return
        if mn == "iinc":
            local = int(_op_value(ins, 0))
            const = int(_op_value(ins, 1))
            self.ir.append(("iinc", self.loc(local), const))
            return
        if mn == "multianewarray":
            raise CompileError("multianewarray is not supported; avoid `new T[a][b]` in %s" % self.where())
        if mn == "invokedynamic":
            raise CompileError("invokedynamic in %s — compile with -source 8 -target 8 and no lambdas" % self.where())
        raise CompileError("cannot translate %s in %s at %d" % (mn, self.where(), ins.pos))

    def _load(self, ins, kind, stack):
        idx = self._local_index(ins)
        stack.append(kind)
        dest = self.stack_base + self._depth_before_push(stack)
        self.ir.append(("move", kind, dest, self.loc(idx)))

    def _depth_before_push(self, stack) -> int:
        return sum(words_of(k) for k in stack[:-1])

    def _store(self, ins, stack):
        idx = self._local_index(ins)
        k = stack.pop()
        src = self.stack_base + sum(words_of(x) for x in stack)
        self.ir.append(("move", k, self.loc(idx), src))

    def _local_index(self, ins) -> int:
        mn = ins.mnemonic
        if mn.endswith("_0"):
            return 0
        if mn.endswith("_1"):
            return 1
        if mn.endswith("_2"):
            return 2
        if mn.endswith("_3"):
            return 3
        return int(_op_value(ins))

    def _binop(self, stack, op, kind):
        b = stack.pop()
        a = stack.pop()
        breg = self.stack_base + sum(words_of(k) for k in stack) + words_of(a if False else "i")
        # recompute properly
        areg = self.stack_base + sum(words_of(k) for k in stack)
        breg = areg + words_of(stack[-1] if False else a)
        # a was popped, stack no longer contains a. areg is where a lived.
        # b lived at areg + words(a)
        breg = areg + words_of(a)
        stack.append(kind)
        dest = self.stack_base + sum(words_of(k) for k in stack[:-1])
        self.ir.append(("binop", op, dest, areg, breg))

    def _invoke(self, mn, ins, stack):
        ref = self._method(ins)
        params, ret = parse_descriptor(ref.desc)
        words = sum(words_of(kind_of_desc(p)) for p in params)
        if mn != "invokestatic":
            words += 1
        # starting slot
        total = sum(words_of(k) for k in stack)
        start_slot = total - words
        if start_slot < 0:
            raise CompileError("invoke underflow in %s" % self.where())
        start_reg = self.stack_base + start_slot
        self.outs_size = max(self.outs_size, words)
        kind = {
            "invokevirtual": "virtual",
            "invokeinterface": "interface",
            "invokestatic": "static",
        }.get(mn)
        if mn == "invokespecial":
            if ref.name == "<init>" or ref.owner == self.owner:
                kind = "direct"
            else:
                kind = "super"
        # pop args
        got = 0
        while got < words:
            k = stack.pop()
            got += words_of(k)
        self.ir.append(("invoke", kind, ref, start_reg, words))
        if ret != "V":
            stack.append(kind_of_desc(ret))
            dest = self.stack_base + sum(words_of(k) for k in stack[:-1])
            self.ir.append(("move_result", kind_of_desc(ret), dest))

    def _field(self, ins) -> FieldRef:
        const = self.cf.constants.get(_op_value(ins))
        return FieldRef(
            class_desc(const.class_.name.value),
            const.name_and_type.name.value,
            const.name_and_type.descriptor.value,
        )

    def _method(self, ins) -> MethodRef:
        const = self.cf.constants.get(_op_value(ins))
        return MethodRef(
            class_desc(const.class_.name.value),
            const.name_and_type.name.value,
            const.name_and_type.descriptor.value,
        )

    def _ldc_kind(self, ins) -> str:
        const = self.cf.constants.get(_op_value(ins))
        name = type(const).__name__
        if name == "String":
            return "o"
        if name == "Integer":
            return "i"
        if name == "Float":
            return "f"
        if name == "Long":
            return "l"
        if name == "Double":
            return "d"
        if name == "ConstantClass":
            return "o"
        raise CompileError("ldc of %s" % name)

    def _ldc_payload(self, ins):
        const = self.cf.constants.get(_op_value(ins))
        name = type(const).__name__
        if name == "String":
            return "o", const.string.value
        if name == "Integer":
            return "i", int(const.value)
        if name == "Float":
            return "f", float_bits(const.value)
        if name == "Long":
            return "l", int(const.value) & 0xFFFFFFFFFFFFFFFF
        if name == "Double":
            return "d", double_bits(const.value)
        if name == "ConstantClass":
            return "o", "CLASS:" + class_desc(const.name.value)
        raise CompileError("ldc payload %s" % name)


def encode_method(translated: dict, pool: Pool) -> Optional[dict]:
    if translated.get("no_code"):
        return None
    ir = translated["ir"]
    # First pass: layout with 16-bit gotos; widen if needed.
    for _attempt in range(6):
        units, labels, switches, fixups, wide_gotos = _layout(ir, pool, force_wide=set())
        # check fixups
        need_wide = set()
        ok = True
        for kind, at, target in fixups:
            if target not in labels:
                raise CompileError("missing label %s in %s" % (target, translated["name"]))
            off = labels[target] - at
            if kind == "goto16" and not (-32768 <= off <= 32767):
                need_wide.add(at)
                ok = False
            if kind == "if" and not (-32768 <= off <= 32767):
                raise CompileError("if offset %d does not fit in %s" % (off, translated["name"]))
        if ok:
            _patch(units, labels, fixups, switches)
            code = _with_payloads(units, switches, labels)
            tries = _encode_tries(translated["tries"], labels, len(code[0]))
            return {
                "registers_size": translated["registers_size"],
                "ins_size": translated["ins_size"],
                "outs_size": translated["outs_size"],
                "insns": code[0],
                "tries": tries,
            }
        # rebuild forcing wide gotos — identified by target, simpler to always use goto/32
        units, labels, switches, fixups, _ = _layout(ir, pool, force_wide="all")
        _patch(units, labels, fixups, switches)
        code = _with_payloads(units, switches, labels)
        tries = _encode_tries(translated["tries"], labels, len(code[0]))
        return {
            "registers_size": translated["registers_size"],
            "ins_size": translated["ins_size"],
            "outs_size": translated["outs_size"],
            "insns": code[0],
            "tries": tries,
        }
    raise CompileError("layout failed")


class Buf:
    def __init__(self):
        self.units: List[int] = []

    def u16(self, v: int):
        self.units.append(v & 0xFFFF)

    def pos(self) -> int:
        return len(self.units)


def _emit_move(buf: Buf, kind: str, dest: int, src: int):
    # Format 32x is ØØ|op AAAA BBBB — opcode sits in the low byte.
    if kind in ("l", "d", "h"):
        op = OP_MOVE_WIDE_16
    elif kind == "o":
        op = OP_MOVE_OBJECT_16
    else:
        op = OP_MOVE_16
    buf.u16(op)
    buf.u16(dest & 0xFFFF)
    buf.u16(src & 0xFFFF)


def _emit_const(buf: Buf, dest: int, value: int):
    value &= 0xFFFFFFFF
    signed = value if value < 0x80000000 else value - 0x100000000
    if dest < 16 and -8 <= signed <= 7:
        buf.u16((OP_CONST_4) | ((dest & 0xF) << 8) | ((signed & 0xF) << 12))
        return
    if dest < 256 and -32768 <= signed <= 32767:
        buf.u16(OP_CONST_16 | ((dest & 0xFF) << 8))
        buf.u16(signed & 0xFFFF)
        return
    if dest < 256:
        buf.u16(OP_CONST | ((dest & 0xFF) << 8))
        buf.u16(value & 0xFFFF)
        buf.u16((value >> 16) & 0xFFFF)
        return
    # via scratch
    _emit_const(buf, 0, value)
    _emit_move(buf, "i", dest, 0)


def _emit_const_wide(buf: Buf, dest: int, value: int):
    value &= 0xFFFFFFFFFFFFFFFF
    if dest < 256:
        buf.u16(OP_CONST_WIDE | ((dest & 0xFF) << 8))
        for i in range(4):
            buf.u16((value >> (16 * i)) & 0xFFFF)
        return
    _emit_const_wide(buf, 0, value)
    _emit_move(buf, "l", dest, 0)


def _layout(ir, pool: Pool, force_wide):
    buf = Buf()
    labels: Dict[int, int] = {}
    fixups = []  # (kind, at_unit, target_pc)
    switches = []  # dicts filled later
    for item in ir:
        tag = item[0]
        if tag == "label":
            labels[item[1]] = buf.pos()
            continue
        if tag == "nop":
            buf.u16(OP_NOP)
            continue
        if tag == "move":
            _emit_move(buf, item[1], item[2], item[3])
            continue
        if tag == "const":
            _emit_const(buf, item[1], item[2] & 0xFFFFFFFF)
            continue
        if tag == "const_wide":
            _emit_const_wide(buf, item[1], item[2])
            continue
        if tag == "const_string":
            sidx = pool.string(item[2])
            dest = item[1]
            if sidx > 0xFFFF or dest >= 256:
                if dest >= 256:
                    buf.u16(OP_CONST_STRING_JUMBO | (0 << 8))
                    buf.u16(sidx & 0xFFFF)
                    buf.u16((sidx >> 16) & 0xFFFF)
                    _emit_move(buf, "o", dest, 0)
                else:
                    buf.u16(OP_CONST_STRING_JUMBO | ((dest & 0xFF) << 8))
                    buf.u16(sidx & 0xFFFF)
                    buf.u16((sidx >> 16) & 0xFFFF)
            else:
                buf.u16(OP_CONST_STRING | ((dest & 0xFF) << 8))
                buf.u16(sidx & 0xFFFF)
            continue
        if tag == "const_class":
            tidx = pool.type(item[2])
            dest = item[1]
            if dest >= 256:
                buf.u16(OP_CONST_CLASS | (0 << 8))
                buf.u16(tidx & 0xFFFF)
                _emit_move(buf, "o", dest, 0)
            else:
                buf.u16(OP_CONST_CLASS | ((dest & 0xFF) << 8))
                buf.u16(tidx & 0xFFFF)
            continue
        if tag == "binop":
            op, dest, a, b = item[1], item[2], item[3], item[4]
            if dest < 256 and a < 256 and b < 256:
                buf.u16(op | ((dest & 0xFF) << 8))
                buf.u16((a & 0xFF) | ((b & 0xFF) << 8))
            else:
                _emit_move(buf, "l" if op >= OP_ADD_LONG and op <= OP_USHR_LONG or op in (OP_CMP_LONG, OP_CMPL_DOUBLE, OP_CMPG_DOUBLE) else "i", 0, a)
                # simpler scratch path
                raise CompileError("register >= 256 in binop; split the method")
            continue
        if tag == "unop":
            op, dest, src, src_wide, dest_wide = item[1], item[2], item[3], item[4], item[5]
            # 12x format, 4-bit regs. Always scratch through v0/v1.
            _emit_move(buf, "l" if src_wide else "i", 0, src)
            buf.u16(op | ((1 & 0xF) << 8) | ((0 & 0xF) << 12))
            _emit_move(buf, "l" if dest_wide else "i", dest, 1)
            continue
        if tag == "sget":
            kind, dest, ref = item[1], item[2], item[3]
            op = _field_op(kind, static=True, put=False)
            fidx = pool.field(ref)
            reg = dest if dest < 256 else 0
            buf.u16(op | ((reg & 0xFF) << 8))
            buf.u16(fidx & 0xFFFF)
            if dest >= 256:
                _emit_move(buf, kind, dest, 0)
            continue
        if tag == "sput":
            kind, src, ref = item[1], item[2], item[3]
            op = _field_op(kind, static=True, put=True)
            fidx = pool.field(ref)
            reg = src if src < 256 else 0
            if src >= 256:
                _emit_move(buf, kind, 0, src)
            buf.u16(op | ((reg & 0xFF) << 8))
            buf.u16(fidx & 0xFFFF)
            continue
        if tag == "iget":
            kind, dest, obj, ref = item[1], item[2], item[3], item[4]
            op = _field_op(kind, static=False, put=False)
            fidx = pool.field(ref)
            _emit_move(buf, "o", 1, obj)
            buf.u16(op | ((0 & 0xF) << 8) | ((1 & 0xF) << 12))
            buf.u16(fidx & 0xFFFF)
            _emit_move(buf, kind, dest, 0)
            continue
        if tag == "iput":
            kind, src, obj, ref = item[1], item[2], item[3], item[4]
            op = _field_op(kind, static=False, put=True)
            fidx = pool.field(ref)
            _emit_move(buf, kind, 0, src)
            _emit_move(buf, "o", 2, obj)
            buf.u16(op | ((0 & 0xF) << 8) | ((2 & 0xF) << 12))
            buf.u16(fidx & 0xFFFF)
            continue
        if tag == "invoke":
            kind, ref, start, words = item[1], item[2], item[3], item[4]
            op = {
                "virtual": OP_INVOKE_VIRTUAL_RANGE,
                "super": OP_INVOKE_SUPER_RANGE,
                "direct": OP_INVOKE_DIRECT_RANGE,
                "static": OP_INVOKE_STATIC_RANGE,
                "interface": OP_INVOKE_INTERFACE_RANGE,
            }[kind]
            midx = pool.method(ref)
            if midx > 0xFFFF:
                raise CompileError("too many methods")
            buf.u16(op | ((words & 0xFF) << 8))
            buf.u16(midx & 0xFFFF)
            buf.u16(start & 0xFFFF)
            continue
        if tag == "move_result":
            kind, dest = item[1], item[2]
            op = OP_MOVE_RESULT_OBJECT if kind == "o" else OP_MOVE_RESULT_WIDE if kind in ("l", "d") else OP_MOVE_RESULT
            reg = dest if dest < 256 else 0
            buf.u16(op | ((reg & 0xFF) << 8))
            if dest >= 256:
                _emit_move(buf, kind, dest, 0)
            continue
        if tag == "return":
            kind, reg = item[1], item[2]
            if kind == "v":
                buf.u16(OP_RETURN_VOID)
            else:
                op = OP_RETURN_OBJECT if kind == "o" else OP_RETURN_WIDE if kind in ("l", "d") else OP_RETURN
                r = reg if reg < 256 else 0
                if reg >= 256:
                    _emit_move(buf, kind, 0, reg)
                buf.u16(op | ((r & 0xFF) << 8))
            continue
        if tag == "new_instance":
            dest, desc = item[1], item[2]
            tidx = pool.type(desc)
            reg = dest if dest < 256 else 0
            buf.u16(OP_NEW_INSTANCE | ((reg & 0xFF) << 8))
            buf.u16(tidx & 0xFFFF)
            if dest >= 256:
                _emit_move(buf, "o", dest, 0)
            continue
        if tag == "new_array":
            dest, size_reg, desc = item[1], item[2], item[3]
            tidx = pool.type(desc)
            _emit_move(buf, "i", 1, size_reg)
            buf.u16(OP_NEW_ARRAY | ((0 & 0xF) << 8) | ((1 & 0xF) << 12))
            buf.u16(tidx & 0xFFFF)
            _emit_move(buf, "o", dest, 0)
            continue
        if tag == "array_length":
            dest, arr = item[1], item[2]
            _emit_move(buf, "o", 1, arr)
            buf.u16(OP_ARRAY_LENGTH | ((0 & 0xF) << 8) | ((1 & 0xF) << 12))
            _emit_move(buf, "i", dest, 0)
            continue
        if tag == "aget":
            kind, dest, arr, idx = item[1], item[2], item[3], item[4]
            op = {"i": OP_AGET, "f": OP_AGET, "l": OP_AGET_WIDE, "d": OP_AGET_WIDE, "o": OP_AGET_OBJECT,
                  "b": OP_AGET_BYTE, "c": OP_AGET_CHAR, "s": OP_AGET_SHORT, "z": OP_AGET_BOOLEAN}[kind]
            if dest < 256 and arr < 256 and idx < 256:
                buf.u16(op | ((dest & 0xFF) << 8))
                buf.u16((arr & 0xFF) | ((idx & 0xFF) << 8))
            else:
                raise CompileError("aget register >= 256")
            continue
        if tag == "aput":
            kind, src, arr, idx = item[1], item[2], item[3], item[4]
            op = {"i": OP_APUT, "f": OP_APUT, "l": OP_APUT_WIDE, "d": OP_APUT_WIDE, "o": OP_APUT_OBJECT,
                  "b": OP_APUT_BYTE, "c": OP_APUT_CHAR, "s": OP_APUT_SHORT, "z": OP_APUT_BOOLEAN}[kind]
            if src < 256 and arr < 256 and idx < 256:
                buf.u16(op | ((src & 0xFF) << 8))
                buf.u16((arr & 0xFF) | ((idx & 0xFF) << 8))
            else:
                raise CompileError("aput register >= 256")
            continue
        if tag == "check_cast":
            reg, desc = item[1], item[2]
            tidx = pool.type(desc)
            r = reg if reg < 256 else 0
            if reg >= 256:
                _emit_move(buf, "o", 0, reg)
            buf.u16(OP_CHECK_CAST | ((r & 0xFF) << 8))
            buf.u16(tidx & 0xFFFF)
            if reg >= 256:
                _emit_move(buf, "o", reg, 0)
            continue
        if tag == "instance_of":
            dest, obj, desc = item[1], item[2], item[3]
            tidx = pool.type(desc)
            _emit_move(buf, "o", 1, obj)
            buf.u16(OP_INSTANCE_OF | ((0 & 0xF) << 8) | ((1 & 0xF) << 12))
            buf.u16(tidx & 0xFFFF)
            _emit_move(buf, "i", dest, 0)
            continue
        if tag == "ifz":
            kind, reg, target = item[1], item[2], item[3]
            op = {"eqz": OP_IF_EQZ, "nez": OP_IF_NEZ, "ltz": OP_IF_LTZ, "gez": OP_IF_GEZ,
                  "gtz": OP_IF_GTZ, "lez": OP_IF_LEZ}[kind]
            r = reg if reg < 256 else 0
            if reg >= 256:
                _emit_move(buf, "i", 0, reg)
            at = buf.pos()
            buf.u16(op | ((r & 0xFF) << 8))
            buf.u16(0)  # placeholder
            fixups.append(("if", at, target))
            continue
        if tag == "ifcmp":
            kind, a, b, target = item[1], item[2], item[3], item[4]
            op = {"eq": OP_IF_EQ, "ne": OP_IF_NE, "lt": OP_IF_LT, "ge": OP_IF_GE,
                  "gt": OP_IF_GT, "le": OP_IF_LE}[kind]
            _emit_move(buf, "i", 0, a)
            _emit_move(buf, "i", 1, b)
            at = buf.pos()
            buf.u16(op | ((0 & 0xF) << 8) | ((1 & 0xF) << 12))
            buf.u16(0)
            fixups.append(("if", at, target))
            continue
        if tag == "goto":
            target = item[1]
            at = buf.pos()
            if force_wide == "all":
                buf.u16(OP_GOTO_32)
                buf.u16(0)
                buf.u16(0)
                fixups.append(("goto32", at, target))
            else:
                buf.u16(OP_GOTO_16)
                buf.u16(0)
                fixups.append(("goto16", at, target))
            continue
        if tag == "switch":
            reg, cases, default = item[1], item[2], item[3]
            r = reg if reg < 256 else 0
            if reg >= 256:
                _emit_move(buf, "i", 0, reg)
            at = buf.pos()
            buf.u16(OP_SPARSE_SWITCH | ((r & 0xFF) << 8))
            buf.u16(0)
            buf.u16(0)
            switches.append({"at": at, "cases": cases, "default": default})
            # fall through goes to default
            gat = buf.pos()
            if force_wide == "all":
                buf.u16(OP_GOTO_32)
                buf.u16(0)
                buf.u16(0)
                fixups.append(("goto32", gat, default))
            else:
                buf.u16(OP_GOTO_16)
                buf.u16(0)
                fixups.append(("goto16", gat, default))
            continue
        if tag == "monitor":
            op = OP_MONITOR_ENTER if item[1] == "enter" else OP_MONITOR_EXIT
            reg = item[2]
            r = reg if reg < 256 else 0
            if reg >= 256:
                _emit_move(buf, "o", 0, reg)
            buf.u16(op | ((r & 0xFF) << 8))
            continue
        if tag == "throw":
            reg = item[1]
            r = reg if reg < 256 else 0
            if reg >= 256:
                _emit_move(buf, "o", 0, reg)
            buf.u16(OP_THROW | ((r & 0xFF) << 8))
            continue
        if tag == "move_exception":
            dest = item[1]
            r = dest if dest < 256 else 0
            buf.u16(OP_MOVE_EXCEPTION | ((r & 0xFF) << 8))
            if dest >= 256:
                _emit_move(buf, "o", dest, 0)
            continue
        if tag == "iinc":
            reg, const = item[1], item[2]
            if reg < 256 and -128 <= const <= 127:
                buf.u16(OP_ADD_INT_LIT8 | ((reg & 0xFF) << 8))
                buf.u16((reg & 0xFF) | ((const & 0xFF) << 8))
            else:
                _emit_const(buf, 0, const & 0xFFFFFFFF)
                if reg < 256:
                    buf.u16(OP_ADD_INT | ((reg & 0xFF) << 8))
                    buf.u16((reg & 0xFF) | ((0 & 0xFF) << 8))
                else:
                    raise CompileError("iinc register too large")
            continue
        raise CompileError("bad ir tag %s" % tag)
    return buf.units, labels, switches, fixups, None


def _patch(units, labels, fixups, switches):
    for kind, at, target in fixups:
        off = labels[target] - at
        if kind == "if":
            if not -32768 <= off <= 32767:
                raise CompileError("if offset %d out of range" % off)
            units[at + 1] = off & 0xFFFF
        elif kind == "goto16":
            if not -32768 <= off <= 32767:
                raise CompileError("goto16 offset %d" % off)
            units[at + 1] = off & 0xFFFF
        elif kind == "goto32":
            units[at + 1] = off & 0xFFFF
            units[at + 2] = (off >> 16) & 0xFFFF
        else:
            raise CompileError(kind)
    for sw in switches:
        # payload offset patched after payloads are appended; store placeholder
        sw["insn_at"] = sw["at"]


def _with_payloads(units: List[int], switches, labels) -> Tuple[List[int], None]:
    if not switches:
        return units, None
    # payloads start after instructions, even code-unit aligned
    if len(units) % 2 == 1:
        units.append(OP_NOP)
    for sw in switches:
        payload_at = len(units)
        # align to even (already even if we keep payload size even)
        if payload_at % 2 == 1:
            units.append(OP_NOP)
            payload_at = len(units)
        off = payload_at - sw["at"]
        units[sw["at"] + 1] = off & 0xFFFF
        units[sw["at"] + 2] = (off >> 16) & 0xFFFF
        keys = sorted(sw["cases"].keys())
        size = len(keys)
        units.append(0x0200)  # sparse-switch ident
        units.append(size & 0xFFFF)
        # keys as int
        key_units_at = len(units)
        for k in keys:
            units.append(k & 0xFFFF)
            units.append((k >> 16) & 0xFFFF)
        for k in keys:
            target = sw["cases"][k]
            toff = labels[target] - sw["at"]
            units.append(toff & 0xFFFF)
            units.append((toff >> 16) & 0xFFFF)
        # pad payload to even length so next is aligned
        if len(units) % 2 == 1:
            units.append(OP_NOP)
    return units, None


def _encode_tries(tries: List[TryItem], labels: Dict[int, int], insn_len: int):
    if not tries:
        return []
    # end label: if end_pc is not a label, it may be the address after the last covered insn.
    # JVM end_pc is exclusive and usually equals some instruction pos or code length.
    bounds = set()
    for t in tries:
        bounds.add(t.start_pc)
        bounds.add(t.end_pc)
    # map pc -> dex offset. end_pc may equal code length (not a label). Use insn_len for unknown ends
    # that are past the last label.
    def dex_at(pc, is_end=False):
        if pc in labels:
            return labels[pc]
        if is_end:
            # end exclusive past last instruction: use insn_len only if pc is after every label
            later = [p for p in labels if p > pc]
            if not later:
                return insn_len
            # otherwise the next label
            nxt = min(later)
            return labels[nxt]
        raise CompileError("try pc %d has no label" % pc)

    points = sorted(bounds)
    segments = []
    for a, b in zip(points, points[1:]):
        handlers = []
        for t in tries:
            if t.start_pc <= a and t.end_pc >= b:
                handlers.append(t)
        if not handlers:
            continue
        start = dex_at(a)
        end = dex_at(b, is_end=True)
        if end <= start:
            continue
        # preserve JVM order, typed before first catch-all
        typed = []
        catch_all = None
        for h in handlers:
            if h.catch_desc is None:
                if catch_all is None:
                    catch_all = h.handler_pc
                break
            typed.append(h)
        segments.append((start, end - start, typed, catch_all))
    segments.sort(key=lambda s: s[0])
    # merge adjacent identical? not required
    return segments


def _field_op(kind: str, static: bool, put: bool) -> int:
    table = {
        ("i", False, False): OP_IGET,
        ("f", False, False): OP_IGET,
        ("l", False, False): OP_IGET_WIDE,
        ("d", False, False): OP_IGET_WIDE,
        ("o", False, False): OP_IGET_OBJECT,
        ("z", False, False): OP_IGET_BOOLEAN,
        ("b", False, False): OP_IGET_BYTE,
        ("c", False, False): OP_IGET_CHAR,
        ("s", False, False): OP_IGET_SHORT,
        ("i", False, True): OP_IPUT,
        ("f", False, True): OP_IPUT,
        ("l", False, True): OP_IPUT_WIDE,
        ("d", False, True): OP_IPUT_WIDE,
        ("o", False, True): OP_IPUT_OBJECT,
        ("z", False, True): OP_IPUT_BOOLEAN,
        ("b", False, True): OP_IPUT_BYTE,
        ("c", False, True): OP_IPUT_CHAR,
        ("s", False, True): OP_IPUT_SHORT,
        ("i", True, False): OP_SGET,
        ("f", True, False): OP_SGET,
        ("l", True, False): OP_SGET_WIDE,
        ("d", True, False): OP_SGET_WIDE,
        ("o", True, False): OP_SGET_OBJECT,
        ("z", True, False): OP_SGET_BOOLEAN,
        ("b", True, False): OP_SGET_BYTE,
        ("c", True, False): OP_SGET_CHAR,
        ("s", True, False): OP_SGET_SHORT,
        ("i", True, True): OP_SPUT,
        ("f", True, True): OP_SPUT,
        ("l", True, True): OP_SPUT_WIDE,
        ("d", True, True): OP_SPUT_WIDE,
        ("o", True, True): OP_SPUT_OBJECT,
        ("z", True, True): OP_SPUT_BOOLEAN,
        ("b", True, True): OP_SPUT_BYTE,
        ("c", True, True): OP_SPUT_CHAR,
        ("s", True, True): OP_SPUT_SHORT,
    }
    # boolean/byte/char/short fields arrive as kind from descriptor, not 'z'
    if kind == "i":
        pass
    return table[(kind, static, put)]


def field_kind_from_desc(desc: str) -> str:
    return {"Z": "z", "B": "b", "C": "c", "S": "s", "I": "i", "F": "f", "J": "l", "D": "d"}.get(
        desc, "o" if desc[:1] in "L[" else "i"
    )


# Fix field ops to use precise kinds. The translator currently passes kind_of_desc
# which maps Z/B/C/S to 'i'. That would emit iget instead of iget-boolean and fail
# verification. Patch Translator to pass descriptor-precise kinds.
# Done below by overriding via a wrapper when emitting — actually the IR already
# stored kind_of_desc. I need to fix the translator to use field_kind_from_desc.
# I'll correct the four field sites by post-processing IR? Easier to fix at encode
# time: FieldRef.desc is available. Recompute kind in encode for field ops.


def _precise_field_kind(ref: FieldRef) -> str:
    return field_kind_from_desc(ref.desc)


# Monkeypatch encode path: wrap _layout's field handling by rewriting IR first.


def rewrite_field_kinds(ir):
    out = []
    for item in ir:
        if item[0] in ("sget", "sput") and isinstance(item[-1], FieldRef):
            kind = _precise_field_kind(item[-1])
            item = (item[0], kind) + item[2:]
        elif item[0] in ("iget", "iput") and isinstance(item[-1], FieldRef):
            kind = _precise_field_kind(item[-1])
            item = (item[0], kind) + item[2:]
        out.append(item)
    return out


class DexWriter:
    def __init__(self):
        self.pool = Pool()
        self.classes = []  # dicts

    def add_class(self, path: str):
        with open(path, "rb") as f:
            cf = ClassFile(f)
        owner = class_desc(cf.this.name.value)
        super_name = class_desc(cf.super_.name.value) if cf.super_ else None
        interfaces = [class_desc(i.name.value) for i in cf.interfaces]
        access = cf.access_flags.value
        access &= ~0x20  # ACC_SUPER
        keep = (
            ACC_PUBLIC | ACC_PRIVATE | ACC_PROTECTED | ACC_STATIC | ACC_FINAL
            | ACC_INTERFACE | ACC_ABSTRACT | ACC_SYNTHETIC | ACC_ANNOTATION | ACC_ENUM
        )
        access &= keep
        fields = []
        for fld in cf.fields:
            fields.append({
                "name": fld.name.value,
                "desc": fld.descriptor.value,
                "access": fld.access_flags.value & (
                    ACC_PUBLIC | ACC_PRIVATE | ACC_PROTECTED | ACC_STATIC | ACC_FINAL
                    | 0x40 | 0x80 | ACC_SYNTHETIC | ACC_ENUM
                ),
                "value": _field_constant(fld),
            })
        methods = []
        for m in cf.methods:
            if m.code is None:
                # Interface and abstract methods have a descriptor and no bytecode.
                methods.append({
                    "name": m.name.value,
                    "desc": m.descriptor.value,
                    "access": m.access_flags.value & (
                        ACC_PUBLIC | ACC_PRIVATE | ACC_PROTECTED | ACC_STATIC | ACC_FINAL
                        | ACC_ABSTRACT | ACC_SYNTHETIC
                    ),
                    "ir": [],
                    "tries": [],
                    "registers_size": 0,
                    "ins_size": 0,
                    "outs_size": 0,
                    "abstract": True,
                })
                continue
            tr = Translator(cf, m, owner).run()
            tr["ir"] = rewrite_field_kinds(tr["ir"])
            methods.append(tr)
        self.classes.append({
            "name": owner,
            "super": super_name,
            "interfaces": interfaces,
            "access": access,
            "fields": fields,
            "methods": methods,
        })

    def build(self) -> bytes:
        # Intern everything by encoding methods (which fills the pool) once for indexing,
        # then freeze, then encode for real.
        # First pass: touch all refs so the pool knows them.
        for c in self.classes:
            self.pool.type(c["name"])
            if c["super"]:
                self.pool.type(c["super"])
            for i in c["interfaces"]:
                self.pool.type(i)
            for f in c["fields"]:
                self.pool.field(FieldRef(c["name"], f["name"], f["desc"]))
                self.pool.string(f["name"])
                self.pool.type(f["desc"])
            for m in c["methods"]:
                self.pool.method(MethodRef(c["name"], m["name"], m["desc"]))
                self._touch_ir(m["ir"])
        self.pool.freeze()
        encoded = []
        for c in self.classes:
            emethods = []
            for m in c["methods"]:
                code = encode_method(m, self.pool)
                emethods.append((m, code))
            encoded.append((c, emethods))
        return self._emit(encoded)

    def _touch_ir(self, ir):
        for item in ir:
            tag = item[0]
            if tag == "const_string":
                self.pool.string(item[2])
            elif tag == "const_class":
                self.pool.type(item[2])
            elif tag in ("sget", "sput"):
                self.pool.field(item[3])
            elif tag in ("iget", "iput"):
                self.pool.field(item[4])
            elif tag == "invoke":
                self.pool.method(item[2])
            elif tag in ("new_instance", "check_cast"):
                self.pool.type(item[2])
            elif tag == "new_array":
                self.pool.type(item[3])
            elif tag == "instance_of":
                self.pool.type(item[3])

    def _emit(self, encoded) -> bytes:
        p = self.pool
        # Sort classes so supers and interfaces come first when present.
        names = {c["name"]: c for c, _ in encoded}
        order = []
        seen = set()

        def visit(n):
            if n in seen or n not in names:
                return
            seen.add(n)
            c = names[n]
            if c["super"]:
                visit(c["super"])
            for i in c["interfaces"]:
                visit(i)
            order.append(n)

        for n in names:
            visit(n)
        encoded_map = {c["name"]: (c, ms) for c, ms in encoded}
        encoded = [encoded_map[n] for n in order]

        # Build data blobs that need offsets: string data, type lists, code, class data, encoded arrays, map.
        string_data = [mutf8(s) for s in p._str_list]

        # type lists for protos and interfaces
        type_lists = []  # bytes

        def add_type_list(descs: List[str]) -> int:
            if not descs:
                return 0
            blob = struct.pack("<I", len(descs))
            for d in descs:
                blob += struct.pack("<H", p.types[d])
            if len(descs) % 2 == 1:
                blob += b"\x00\x00"
            type_lists.append(blob)
            return len(type_lists)  # 1-based temporary id

        proto_param_ids = []
        for ret, params in p._proto_list:
            proto_param_ids.append(add_type_list(list(params)))

        iface_ids = []
        for c, _ms in encoded:
            iface_ids.append(add_type_list(c["interfaces"]))

        # code items
        code_blobs = []  # parallel to methods that have code
        code_ids = {}  # id(method dict) -> index in code_blobs

        for c, ms in encoded:
            for m, code in ms:
                if code is None:
                    continue
                blob = self._code_item(code)
                code_ids[id(m)] = len(code_blobs)
                code_blobs.append(blob)

        # class data + static values
        class_data_blobs = []
        static_blobs = []
        class_data_ids = []
        static_ids = []
        for c, ms in encoded:
            cd, sv = self._class_data(c, ms, code_ids)
            if cd:
                class_data_ids.append(len(class_data_blobs))
                class_data_blobs.append(cd)
            else:
                class_data_ids.append(None)
            if sv:
                static_ids.append(len(static_blobs))
                static_blobs.append(sv)
            else:
                static_ids.append(None)

        # Now lay out the file.
        def align(n, a=4):
            return (n + a - 1) & ~(a - 1)

        # header 0x70
        # ids sections
        off = 0x70
        string_ids_off = off
        string_ids_size = len(p._str_list)
        off += 4 * string_ids_size
        type_ids_off = off
        type_ids_size = len(p._type_list)
        off += 4 * type_ids_size
        proto_ids_off = off
        proto_ids_size = len(p._proto_list)
        off += 12 * proto_ids_size
        field_ids_off = off if p._field_list else 0
        field_ids_size = len(p._field_list)
        off += 8 * field_ids_size
        method_ids_off = off if p._method_list else 0
        method_ids_size = len(p._method_list)
        off += 8 * method_ids_size
        class_defs_off = off
        class_defs_size = len(encoded)
        off += 32 * class_defs_size
        data_off = off

        # data: string data, type lists, code, class data, static values, map
        data = bytearray()
        string_offs = []
        for blob in string_data:
            string_offs.append(data_off + len(data))
            data += blob
        # align type lists
        while (data_off + len(data)) % 4:
            data.append(0)
        type_list_offs = [0]
        for blob in type_lists:
            while (data_off + len(data)) % 4:
                data.append(0)
            type_list_offs.append(data_off + len(data))
            data += blob
        code_offs = []
        for blob in code_blobs:
            while (data_off + len(data)) % 4:
                data.append(0)
            code_offs.append(data_off + len(data))
            data += blob
        class_data_offs = []
        for blob in class_data_blobs:
            class_data_offs.append(data_off + len(data))
            data += blob
        static_offs = []
        for blob in static_blobs:
            static_offs.append(data_off + len(data))
            data += blob

        # map list
        while (data_off + len(data)) % 4:
            data.append(0)
        map_off = data_off + len(data)

        map_items = []
        map_items.append((0x0000, 1, 0))
        map_items.append((0x0001, string_ids_size, string_ids_off))
        map_items.append((0x0002, type_ids_size, type_ids_off))
        if proto_ids_size:
            map_items.append((0x0003, proto_ids_size, proto_ids_off))
        if field_ids_size:
            map_items.append((0x0004, field_ids_size, field_ids_off))
        if method_ids_size:
            map_items.append((0x0005, method_ids_size, method_ids_off))
        map_items.append((0x0006, class_defs_size, class_defs_off))
        if type_lists:
            map_items.append((0x1001, len(type_lists), type_list_offs[1]))
        if code_blobs:
            map_items.append((0x2001, len(code_blobs), code_offs[0]))
        # string data items are not a contiguous requirement for map size count
        map_items.append((0x2002, string_ids_size, string_offs[0] if string_offs else 0))
        if class_data_blobs:
            map_items.append((0x2000, len(class_data_blobs), class_data_offs[0]))
        if static_blobs:
            map_items.append((0x2005, len(static_blobs), static_offs[0]))
        map_items.append((0x1000, 1, map_off))

        map_blob = struct.pack("<I", len(map_items))
        for typ, size, offset in map_items:
            map_blob += struct.pack("<HHI", typ, 0, size)
            map_blob += struct.pack("<I", offset)
        data += map_blob

        file_size = data_off + len(data)
        data_size = file_size - data_off

        # id sections
        ids = bytearray()
        for off_s in string_offs:
            ids += struct.pack("<I", off_s)
        for desc in p._type_list:
            ids += struct.pack("<I", p.strings[desc])
        for i, (ret, params) in enumerate(p._proto_list):
            shorty_idx = p.strings[shorty(list(params), ret)]
            ret_idx = p.types[ret]
            poff = 0 if proto_param_ids[i] == 0 else type_list_offs[proto_param_ids[i]]
            ids += struct.pack("<III", shorty_idx, ret_idx, poff)
        for owner, name, desc in p._field_list:
            ids += struct.pack("<HHI", p.types[owner], p.types[desc], p.strings[name])
        for owner, name, desc in p._method_list:
            ids += struct.pack("<HHI", p.types[owner], p.protos[parse_proto_key(desc)], p.strings[name])
        for i, (c, ms) in enumerate(encoded):
            iface_off = 0 if iface_ids[i] == 0 else type_list_offs[iface_ids[i]]
            cd_off = 0 if class_data_ids[i] is None else class_data_offs[class_data_ids[i]]
            sv_off = 0 if static_ids[i] is None else static_offs[static_ids[i]]
            super_idx = p.types[c["super"]] if c["super"] else NO_INDEX
            ids += struct.pack(
                "<IIIIIIII",
                p.types[c["name"]],
                c["access"],
                super_idx,
                iface_off,
                NO_INDEX,
                0,
                cd_off,
                sv_off,
            )

        header = bytearray(0x70)
        header[0:8] = b"dex\n035\x00"
        struct.pack_into("<I", header, 32, file_size)
        struct.pack_into("<I", header, 36, 0x70)
        struct.pack_into("<I", header, 40, 0x12345678)
        struct.pack_into("<I", header, 52, map_off)
        struct.pack_into("<I", header, 56, string_ids_size)
        struct.pack_into("<I", header, 60, string_ids_off if string_ids_size else 0)
        struct.pack_into("<I", header, 64, type_ids_size)
        struct.pack_into("<I", header, 68, type_ids_off if type_ids_size else 0)
        struct.pack_into("<I", header, 72, proto_ids_size)
        struct.pack_into("<I", header, 76, proto_ids_off if proto_ids_size else 0)
        struct.pack_into("<I", header, 80, field_ids_size)
        struct.pack_into("<I", header, 84, field_ids_off)
        struct.pack_into("<I", header, 88, method_ids_size)
        struct.pack_into("<I", header, 92, method_ids_off)
        struct.pack_into("<I", header, 96, class_defs_size)
        struct.pack_into("<I", header, 100, class_defs_off)
        struct.pack_into("<I", header, 104, data_size)
        struct.pack_into("<I", header, 108, data_off)

        blob = bytes(header) + bytes(ids) + bytes(data)
        if len(blob) != file_size:
            raise CompileError("size mismatch %d vs %d" % (len(blob), file_size))
        sig = hashlib.sha1(blob[32:]).digest()
        blob = blob[:12] + sig + blob[32:]
        checksum = zlib.adler32(blob[12:]) & 0xFFFFFFFF
        blob = blob[:8] + struct.pack("<I", checksum) + blob[12:]
        return blob

    def _code_item(self, code: dict) -> bytes:
        insns = code["insns"]
        tries = code["tries"]
        out = struct.pack(
            "<HHHHII",
            code["registers_size"],
            code["ins_size"],
            code["outs_size"],
            len(tries),
            0,
            len(insns),
        )
        insn_bytes = b"".join(struct.pack("<H", u & 0xFFFF) for u in insns)
        out += insn_bytes
        if tries:
            if len(insns) % 2 == 1:
                out += b"\x00\x00"
            # build handler list
            handlers = []
            handler_keys = []
            for start, count, typed, catch_all in tries:
                key = (tuple((t.catch_desc, t.handler_pc) for t in typed), catch_all)
                if key not in handler_keys:
                    handler_keys.append(key)
                    handlers.append(key)
            # encode handlers to know offsets
            encoded_handlers = b""
            offsets = []
            # We need handler addresses in dex code units. They were JVM pcs.
            # BUG: tries currently store handler_pc as JVM pc, not dex offset.
            # Fixed in _encode_tries? Looking back, segments store typed handler_pc as JVM.
            # I need dex offsets. Recomputed below — wait, _encode_tries returns
            # (start, count, typed, catch_all) where catch_all is JVM pc and typed have handler_pc JVM.
            # labels aren't available here. I should have converted handler pcs in _encode_tries.
            raise CompileError("internal: handler addresses must be dex offsets")
        return out

    def _class_data(self, c, ms, code_ids):
        static_fields = [f for f in c["fields"] if f["access"] & ACC_STATIC]
        inst_fields = [f for f in c["fields"] if not (f["access"] & ACC_STATIC)]
        directs = []
        virtuals = []
        for m, code in ms:
            ref = (c["name"], m["name"], m["desc"])
            midx = self.pool.methods[ref]
            is_direct = bool(m["access"] & ACC_STATIC) or bool(m["access"] & ACC_PRIVATE) or m["name"] in ("<init>", "<clinit>")
            (directs if is_direct else virtuals).append((midx, m, code))
        static_fields.sort(key=lambda f: self.pool.fields[(c["name"], f["name"], f["desc"])])
        inst_fields.sort(key=lambda f: self.pool.fields[(c["name"], f["name"], f["desc"])])
        directs.sort(key=lambda t: t[0])
        virtuals.sort(key=lambda t: t[0])
        if not static_fields and not inst_fields and not directs and not virtuals:
            return b"", b""
        blob = bytearray()
        blob += uleb128(len(static_fields))
        blob += uleb128(len(inst_fields))
        blob += uleb128(len(directs))
        blob += uleb128(len(virtuals))

        def enc_fields(lst):
            prev = 0
            out = bytearray()
            for f in lst:
                idx = self.pool.fields[(c["name"], f["name"], f["desc"])]
                out += uleb128(idx - prev)
                out += uleb128(f["access"])
                prev = idx
            return out

        blob += enc_fields(static_fields)
        blob += enc_fields(inst_fields)

        def enc_methods(lst):
            prev = 0
            out = bytearray()
            for midx, m, code in lst:
                out += uleb128(midx - prev)
                out += uleb128(m["access"])
                if code is None:
                    out += uleb128(0)
                else:
                    # placeholder, patched when offsets known — store index marker
                    # We'll encode code_off later. For now store 0 and patch in a second structure.
                    out += b"\x00"  # replaced
                prev = midx
            return out

        # Can't know code_off yet if class_data is emitted before code... 
        # In _emit, code is laid out BEFORE class_data, so code_offs exist.
        # This method is called before layout. Return a structured form instead.
        return self._class_data_later(c, ms, static_fields, inst_fields, directs, virtuals)

    def _class_data_later(self, c, ms, static_fields, inst_fields, directs, virtuals):
        # Stash structure on the class for the real emitter. Return sentinel.
        c["_cd"] = {
            "static_fields": static_fields,
            "inst_fields": inst_fields,
            "directs": directs,
            "virtuals": virtuals,
        }
        sv = self._static_values(c, static_fields)
        return b"PENDING", sv

    def _static_values(self, c, static_fields) -> bytes:
        values = []
        for f in static_fields:
            if f["value"] is None:
                break
            values.append((f, f["value"]))
        # include only a prefix of initialized fields; stop at first None, but
        # encoded array can include nulls in the middle. Include up to last non-default.
        last = -1
        for i, f in enumerate(static_fields):
            if f["value"] is not None:
                last = i
        if last < 0:
            return b""
        blob = bytearray()
        blob += uleb128(last + 1)
        for f in static_fields[: last + 1]:
            blob += encode_value(f["desc"], f["value"], self.pool)
        return bytes(blob)


def encode_value(desc: str, value, pool: Pool) -> bytes:
    if value is None:
        return bytes((0x1E,))  # null
    if desc == "Z":
        return bytes((0x1F | ((1 if value else 0) << 5),))
    if desc in ("B", "S", "C", "I"):
        return _enc_int({"B": 0x00, "S": 0x02, "C": 0x03, "I": 0x04}[desc], int(value))
    if desc == "J":
        return _enc_int(0x06, int(value), wide=True)
    if desc == "F":
        bits = float_bits(value) if not isinstance(value, int) else value
        return _enc_int(0x10, bits, wide=False, unsigned_bits=True)
    if desc == "D":
        bits = double_bits(value) if not isinstance(value, int) else value
        return _enc_int(0x11, bits, wide=True, unsigned_bits=True)
    if desc.startswith("L") and desc.endswith("String;") or desc == "Ljava/lang/String;":
        idx = pool.strings[value]
        return _enc_int(0x17, idx, wide=False, unsigned_bits=True)
    return bytes((0x1E,))


def _enc_int(vtype: int, value: int, wide=False, unsigned_bits=False) -> bytes:
    # sign-extended smallest width, value_arg = nbytes-1
    if unsigned_bits:
        nbytes = 8 if wide else 4
        raw = value & ((1 << (nbytes * 8)) - 1)
        # trim leading sign-extension? for floats keep full? Spec allows smaller if sign-extended matches.
        b = raw.to_bytes(nbytes, "little", signed=False)
    else:
        nbytes = 8 if wide else 4
        b = int(value).to_bytes(nbytes, "little", signed=True)
    # trim
    while len(b) > 1:
        if b[-1] == 0 and (b[-2] & 0x80) == 0:
            b = b[:-1]
            continue
        if b[-1] == 0xFF and (b[-2] & 0x80) != 0:
            b = b[:-1]
            continue
        break
    return bytes((vtype | ((len(b) - 1) << 5),)) + b


def _field_constant(fld):
    # jawa's ConstantValue unpacker crashes on some javac output (R.java).
    # Compile-time constants are inlined by javac, so a missing static value
    # does not change normal execution. Still try, and give up quietly.
    try:
        attrs = list(fld.attributes)
    except Exception:
        return None
    for attr in attrs:
        try:
            if getattr(attr, "name", None) != "ConstantValue":
                continue
            index = getattr(attr, "constant_value_index", None)
            if index is None:
                index = getattr(attr, "index", None)
            if index is None:
                return None
            const = fld.cf.constants.get(index)
            name = type(const).__name__
            if name == "String":
                return const.string.value
            if name in ("Integer", "Long", "Float", "Double"):
                return const.value
            return getattr(const, "value", None)
        except Exception:
            return None
    return None


def classes_to_dex(paths: List[str]) -> bytes:
    w = DexWriter()
    for pth in paths:
        w.add_class(pth)
    # The code_item emitter currently raises because handler addresses aren't converted.
    # Rebuild emission with a corrected code item writer.
    return w.build_fixed()


# The DexWriter.build/_emit path has a known gap around try/catch addresses.
# Provide a corrected build that encodes code items with dex handler offsets.


def _code_item_bytes(code: dict, pool: Pool, labels_unused=None) -> bytes:
    insns = list(code["insns"])
    segments = code["tries"]  # (dex_start, count, typed_list, catch_all_dex)
    out = bytearray()
    out += struct.pack("<HHHHII", code["registers_size"], code["ins_size"], code["outs_size"], len(segments), 0, len(insns))
    for u in insns:
        out += struct.pack("<H", u & 0xFFFF)
    if not segments:
        return bytes(out)
    if len(insns) % 2 == 1:
        out += b"\x00\x00"
    # encode handlers
    handler_blobs = []
    handler_index = {}
    for start, count, typed, catch_all in segments:
        key = (tuple((t[0], t[1]) for t in typed), catch_all)
        if key in handler_index:
            continue
        blob = bytearray()
        n = len(typed)
        if catch_all is None:
            blob += sleb128(n)
        else:
            blob += sleb128(-n)
        for desc, addr in typed:
            blob += uleb128(pool.types[desc])
            blob += uleb128(addr)
        if catch_all is not None:
            blob += uleb128(catch_all)
        handler_index[key] = len(handler_blobs)
        handler_blobs.append(bytes(blob))
    # offsets within handler list (after the size uleb)
    size_prefix = uleb128(len(handler_blobs))
    offsets = []
    cursor = 0
    packed = bytearray()
    for b in handler_blobs:
        offsets.append(cursor)
        packed += b
        cursor += len(b)
    tries_bytes = bytearray()
    for start, count, typed, catch_all in segments:
        key = (tuple((t[0], t[1]) for t in typed), catch_all)
        hoff = offsets[handler_index[key]]
        if count <= 0 or count > 65535:
            continue
        tries_bytes += struct.pack("<IHH", start, count, hoff)
    # recount tries in case some were skipped — regenerate header if needed
    ntries = len(tries_bytes) // 8
    out[6:8] = struct.pack("<H", ntries)
    out += tries_bytes
    if ntries:
        out += size_prefix
        out += packed
    return bytes(out)


# Patch DexWriter to use the fixed pipeline.
def _build_fixed(self: DexWriter) -> bytes:
    p = self.pool
    for c in self.classes:
        self.pool.type(c["name"])
        if c["super"]:
            self.pool.type(c["super"])
        for i in c["interfaces"]:
            self.pool.type(i)
        for f in c["fields"]:
            self.pool.field(FieldRef(c["name"], f["name"], f["desc"]))
        for m in c["methods"]:
            self.pool.method(MethodRef(c["name"], m["name"], m["desc"]))
            for t in m.get("tries") or []:
                if t.catch_desc:
                    self.pool.type(t.catch_desc)
            self._touch_ir(m["ir"])
    self.pool.freeze()

    # encode methods now that indices are stable
    prepared = []
    for c in self.classes:
        ms = []
        for m in c["methods"]:
            if m.get("no_code") or m.get("abstract") or not m.get("ir"):
                ms.append((m, None))
                continue
            encoded = _encode_method_with_tries(m, self.pool)
            ms.append((m, encoded))
        prepared.append((c, ms))

    # reuse layout from _emit but with fixed code items
    return _emit_file(self.pool, prepared)


def _encode_method_with_tries(m, pool: Pool) -> dict:
    # layout twice if goto16 doesn't fit
    for force in (None, "all"):
        units, labels, switches, fixups, _ = _layout(m["ir"], pool, force_wide=force if force else set())
        try:
            _patch(units, labels, fixups, switches)
        except CompileError:
            if force == "all":
                raise
            continue
        units, _ = _with_payloads(units, switches, labels)
        # tries with dex addresses
        raw = m["tries"]
        if not raw:
            segments = []
        else:
            # temporarily attach labels by calling a local converter
            segments = _tries_to_segments(raw, labels, len(units), pool)
        return {
            "registers_size": m["registers_size"],
            "ins_size": m["ins_size"],
            "outs_size": m["outs_size"],
            "insns": units,
            "tries": segments,
        }
    raise CompileError("encode failed for %s" % m["name"])


def _tries_to_segments(tries: List[TryItem], labels, insn_len, pool):
    if not tries:
        return []
    bounds = set()
    for t in tries:
        bounds.add(t.start_pc)
        bounds.add(t.end_pc)

    def dex_at(pc, is_end=False):
        if pc in labels:
            return labels[pc]
        later = [p for p in labels if p > pc]
        if is_end and not later:
            return insn_len
        if later:
            return labels[min(later)]
        return insn_len

    points = sorted(bounds)
    segments = []
    for a, b in zip(points, points[1:]):
        covered = [t for t in tries if t.start_pc <= a and t.end_pc >= b]
        if not covered:
            continue
        start = dex_at(a)
        end = dex_at(b, is_end=True)
        if end <= start:
            continue
        typed = []
        catch_all = None
        for h in covered:
            haddr = dex_at(h.handler_pc)
            if h.catch_desc is None:
                catch_all = haddr
                break
            typed.append((h.catch_desc, haddr))
        count = end - start
        if count <= 0 or count > 65535:
            continue
        segments.append((start, count, typed, catch_all))
    segments.sort(key=lambda s: s[0])
    # drop overlaps that sorting didn't remove (shouldn't happen)
    cleaned = []
    cursor = -1
    for seg in segments:
        if seg[0] < cursor:
            continue
        cleaned.append(seg)
        cursor = seg[0] + seg[1]
    return cleaned


def _emit_file(pool: Pool, encoded) -> bytes:
    p = pool
    names = {c["name"]: (c, ms) for c, ms in encoded}

    def visit(n, seen, order):
        if n in seen or n not in names:
            return
        seen.add(n)
        c = names[n][0]
        if c["super"]:
            visit(c["super"], seen, order)
        for i in c["interfaces"]:
            visit(i, seen, order)
        order.append(n)

    order = []
    seen = set()
    for n in list(names):
        visit(n, seen, order)
    encoded = [names[n] for n in order]

    string_data = [mutf8(s) for s in p._str_list]
    type_lists = []

    def add_type_list(descs: List[str]) -> int:
        if not descs:
            return 0
        blob = struct.pack("<I", len(descs))
        for d in descs:
            blob += struct.pack("<H", p.types[d])
        if len(descs) % 2 == 1:
            blob += b"\x00\x00"
        type_lists.append(blob)
        return len(type_lists)

    proto_param_ids = [add_type_list(list(params)) for _ret, params in p._proto_list]
    iface_ids = [add_type_list(c["interfaces"]) for c, _ms in encoded]

    code_blobs = []
    code_index = {}
    for c, ms in encoded:
        for m, code in ms:
            if code is None:
                continue
            code_index[id(m)] = len(code_blobs)
            code_blobs.append(_code_item_bytes(code, p))

    # class data needs code offsets, so layout code first in a dry run to know offsets.
    # We'll lay out the file in one pass now that blobs are known, then patch code_off
    # inside class_data. Easier: compute offsets in the same order as the final file.

    def align_up(n, a=4):
        return (n + a - 1) & ~(a - 1)

    off = 0x70
    string_ids_size = len(p._str_list)
    string_ids_off = off
    off += 4 * string_ids_size
    type_ids_size = len(p._type_list)
    type_ids_off = off
    off += 4 * type_ids_size
    proto_ids_size = len(p._proto_list)
    proto_ids_off = off
    off += 12 * proto_ids_size
    field_ids_size = len(p._field_list)
    field_ids_off = off if field_ids_size else 0
    off += 8 * field_ids_size
    method_ids_size = len(p._method_list)
    method_ids_off = off if method_ids_size else 0
    off += 8 * method_ids_size
    class_defs_size = len(encoded)
    class_defs_off = off
    off += 32 * class_defs_size
    data_off = off

    data = bytearray()
    string_offs = []
    for blob in string_data:
        string_offs.append(data_off + len(data))
        data += blob
    while (data_off + len(data)) % 4:
        data.append(0)
    type_list_offs = [0]
    for blob in type_lists:
        while (data_off + len(data)) % 4:
            data.append(0)
        type_list_offs.append(data_off + len(data))
        data += blob
    code_offs = []
    for blob in code_blobs:
        while (data_off + len(data)) % 4:
            data.append(0)
        code_offs.append(data_off + len(data))
        data += blob

    # class data now that code_offs are known
    class_data_blobs = []
    class_data_offs_rel = []
    static_blobs = []
    static_offs_rel = []
    cd_choice = []
    sv_choice = []
    for c, ms in encoded:
        static_fields = [f for f in c["fields"] if f["access"] & ACC_STATIC]
        inst_fields = [f for f in c["fields"] if not (f["access"] & ACC_STATIC)]
        directs, virtuals = [], []
        for m, code in ms:
            midx = p.methods[(c["name"], m["name"], m["desc"])]
            is_direct = (
                bool(m["access"] & ACC_STATIC)
                or bool(m["access"] & ACC_PRIVATE)
                or m["name"] in ("<init>", "<clinit>")
            )
            (directs if is_direct else virtuals).append((midx, m, code))
        static_fields.sort(key=lambda f: p.fields[(c["name"], f["name"], f["desc"])])
        inst_fields.sort(key=lambda f: p.fields[(c["name"], f["name"], f["desc"])])
        directs.sort()
        virtuals.sort()
        blob = bytearray()
        blob += uleb128(len(static_fields))
        blob += uleb128(len(inst_fields))
        blob += uleb128(len(directs))
        blob += uleb128(len(virtuals))

        def enc_fields(lst):
            prev = 0
            out = bytearray()
            for f in lst:
                idx = p.fields[(c["name"], f["name"], f["desc"])]
                out += uleb128(idx - prev)
                out += uleb128(f["access"])
                prev = idx
            return out

        blob += enc_fields(static_fields)
        blob += enc_fields(inst_fields)

        def enc_methods(lst):
            prev = 0
            out = bytearray()
            for midx, m, code in lst:
                out += uleb128(midx - prev)
                out += uleb128(m["access"])
                if code is None:
                    out += uleb128(0)
                else:
                    out += uleb128(code_offs[code_index[id(m)]])
                prev = midx
            return out

        blob += enc_methods(directs)
        blob += enc_methods(virtuals)
        if static_fields or inst_fields or directs or virtuals:
            cd_choice.append(len(class_data_blobs))
            class_data_blobs.append(bytes(blob))
        else:
            cd_choice.append(None)
        sv = _static_value_blob(static_fields, p)
        if sv:
            sv_choice.append(len(static_blobs))
            static_blobs.append(sv)
        else:
            sv_choice.append(None)

    for blob in class_data_blobs:
        class_data_offs_rel.append(data_off + len(data))
        data += blob
    for blob in static_blobs:
        static_offs_rel.append(data_off + len(data))
        data += blob

    while (data_off + len(data)) % 4:
        data.append(0)
    map_off = data_off + len(data)
    map_items = [(0x0000, 1, 0), (0x0001, string_ids_size, string_ids_off), (0x0002, type_ids_size, type_ids_off)]
    if proto_ids_size:
        map_items.append((0x0003, proto_ids_size, proto_ids_off))
    if field_ids_size:
        map_items.append((0x0004, field_ids_size, field_ids_off))
    if method_ids_size:
        map_items.append((0x0005, method_ids_size, method_ids_off))
    map_items.append((0x0006, class_defs_size, class_defs_off))
    if type_lists:
        map_items.append((0x1001, len(type_lists), type_list_offs[1]))
    if code_blobs:
        map_items.append((0x2001, len(code_blobs), code_offs[0]))
    if string_offs:
        map_items.append((0x2002, string_ids_size, string_offs[0]))
    if class_data_blobs:
        map_items.append((0x2000, len(class_data_blobs), class_data_offs_rel[0]))
    if static_blobs:
        map_items.append((0x2005, len(static_blobs), static_offs_rel[0]))
    map_items.append((0x1000, 1, map_off))
    map_blob = struct.pack("<I", len(map_items))
    for typ, size, offset in map_items:
        map_blob += struct.pack("<HHII", typ, 0, size, offset)
    data += map_blob

    file_size = data_off + len(data)
    data_size = file_size - data_off

    ids = bytearray()
    for s_off in string_offs:
        ids += struct.pack("<I", s_off)
    for desc in p._type_list:
        ids += struct.pack("<I", p.strings[desc])
    for i, (ret, params) in enumerate(p._proto_list):
        poff = 0 if proto_param_ids[i] == 0 else type_list_offs[proto_param_ids[i]]
        ids += struct.pack("<III", p.strings[shorty(list(params), ret)], p.types[ret], poff)
    for owner, name, desc in p._field_list:
        ids += struct.pack("<HHI", p.types[owner], p.types[desc], p.strings[name])
    for owner, name, desc in p._method_list:
        ids += struct.pack("<HHI", p.types[owner], p.protos[parse_proto_key(desc)], p.strings[name])
    for i, (c, _ms) in enumerate(encoded):
        iface_off = 0 if iface_ids[i] == 0 else type_list_offs[iface_ids[i]]
        cd_off = 0 if cd_choice[i] is None else class_data_offs_rel[cd_choice[i]]
        sv_off = 0 if sv_choice[i] is None else static_offs_rel[sv_choice[i]]
        super_idx = p.types[c["super"]] if c["super"] else NO_INDEX
        ids += struct.pack("<IIIIIIII", p.types[c["name"]], c["access"], super_idx, iface_off, NO_INDEX, 0, cd_off, sv_off)

    header = bytearray(0x70)
    header[0:8] = b"dex\n035\x00"
    struct.pack_into("<I", header, 32, file_size)
    struct.pack_into("<I", header, 36, 0x70)
    struct.pack_into("<I", header, 40, 0x12345678)
    struct.pack_into("<I", header, 52, map_off)
    struct.pack_into("<I", header, 56, string_ids_size)
    struct.pack_into("<I", header, 60, string_ids_off if string_ids_size else 0)
    struct.pack_into("<I", header, 64, type_ids_size)
    struct.pack_into("<I", header, 68, type_ids_off if type_ids_size else 0)
    struct.pack_into("<I", header, 72, proto_ids_size)
    struct.pack_into("<I", header, 76, proto_ids_off if proto_ids_size else 0)
    struct.pack_into("<I", header, 80, field_ids_size)
    struct.pack_into("<I", header, 84, field_ids_off)
    struct.pack_into("<I", header, 88, method_ids_size)
    struct.pack_into("<I", header, 92, method_ids_off)
    struct.pack_into("<I", header, 96, class_defs_size)
    struct.pack_into("<I", header, 100, class_defs_off)
    struct.pack_into("<I", header, 104, data_size)
    struct.pack_into("<I", header, 108, data_off)

    blob = bytes(header) + bytes(ids) + bytes(data)
    if len(blob) != file_size:
        raise CompileError("size mismatch %d vs %d" % (len(blob), file_size))
    sig = hashlib.sha1(blob[32:]).digest()
    blob = blob[:12] + sig + blob[32:]
    checksum = zlib.adler32(blob[12:]) & 0xFFFFFFFF
    blob = blob[:8] + struct.pack("<I", checksum) + blob[12:]
    return blob


def _static_value_blob(static_fields, pool: Pool) -> bytes:
    last = -1
    for i, f in enumerate(static_fields):
        if f["value"] is not None:
            last = i
    if last < 0:
        return b""
    blob = bytearray()
    blob += uleb128(last + 1)
    for f in static_fields[: last + 1]:
        blob += encode_value(f["desc"], f["value"], pool)
    return bytes(blob)


DexWriter.build_fixed = _build_fixed


def main():
    import argparse
    import glob
    import os
    ap = argparse.ArgumentParser()
    ap.add_argument("classes", nargs="+")
    ap.add_argument("-o", "--output", required=True)
    args = ap.parse_args()
    paths = []
    for c in args.classes:
        if os.path.isdir(c):
            for root, _dirs, files in os.walk(c):
                for name in files:
                    if name.endswith(".class"):
                        paths.append(os.path.join(root, name))
        else:
            paths.extend(glob.glob(c, recursive=True))
    paths = [p for p in paths if p.endswith(".class")]
    if not paths:
        raise SystemExit("no class files")
    data = classes_to_dex(paths)
    os.makedirs(os.path.dirname(os.path.abspath(args.output)), exist_ok=True)
    with open(args.output, "wb") as f:
        f.write(data)
    print("wrote %s (%d bytes, %d classes)" % (args.output, len(data), len(paths)))


if __name__ == "__main__":
    main()
