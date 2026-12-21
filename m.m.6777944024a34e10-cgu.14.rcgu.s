	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.14"
	.def	_ZN3std6thread5local17LocalKey$LT$T$GT$4with17h6d8a9b18840e6067E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN3std6thread5local17LocalKey$LT$T$GT$4with17h6d8a9b18840e6067E,unique,0
	.globl	_ZN3std6thread5local17LocalKey$LT$T$GT$4with17h6d8a9b18840e6067E
	.p2align	4
_ZN3std6thread5local17LocalKey$LT$T$GT$4with17h6d8a9b18840e6067E:
.seh_proc _ZN3std6thread5local17LocalKey$LT$T$GT$4with17h6d8a9b18840e6067E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, rcx
	xor	ecx, ecx
	call	qword ptr [rax]
	test	rax, rax
	je	.LBB0_2
	mov	rcx, qword ptr [rax]
	mov	rdx, qword ptr [rax + 8]
	lea	r8, [rcx + 1]
	mov	qword ptr [rax], r8
	mov	rax, rcx
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	ret
.LBB0_2:
	lea	rcx, [rip + anon.962fa589a88b3c3ef2206b64a08e15f7.1.llvm.3800147336620868194]
	call	_ZN3std6thread5local18panic_access_error17h257b1e6bfd10f5eaE
	int3
	.seh_endproc

	.def	_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$13push_back_mut17h759a993c6eb0d338E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$13push_back_mut17h759a993c6eb0d338E,unique,1
	.globl	_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$13push_back_mut17h759a993c6eb0d338E
	.p2align	4
_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$13push_back_mut17h759a993c6eb0d338E:
.seh_proc _ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$13push_back_mut17h759a993c6eb0d338E
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	esi, edx
	mov	rdi, rcx
	mov	rax, qword ptr [rcx]
	mov	rcx, qword ptr [rcx + 24]
	cmp	rcx, rax
	jne	.LBB1_2
	mov	rcx, rdi
	call	_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$4grow17h2ba8f144f70e7c20E.llvm.3800147336620868194
	mov	rax, qword ptr [rdi]
	mov	rcx, qword ptr [rdi + 24]
.LBB1_2:
	lea	rdx, [rcx + 1]
	mov	qword ptr [rdi + 24], rdx
	add	rcx, qword ptr [rdi + 16]
	xor	edx, edx
	cmp	rcx, rax
	cmovae	rdx, rax
	sub	rcx, rdx
	mov	rdx, qword ptr [rdi + 8]
	lea	rax, [rdx + 4*rcx]
	mov	dword ptr [rdx + 4*rcx], esi
	.seh_startepilogue
	add	rsp, 40
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
	.seh_endproc

	.def	_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$4grow17h2ba8f144f70e7c20E.llvm.3800147336620868194;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$4grow17h2ba8f144f70e7c20E.llvm.3800147336620868194,unique,2
	.globl	_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$4grow17h2ba8f144f70e7c20E.llvm.3800147336620868194
	.p2align	4
_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$4grow17h2ba8f144f70e7c20E.llvm.3800147336620868194:
.seh_proc _ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$4grow17h2ba8f144f70e7c20E.llvm.3800147336620868194
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 32
	.seh_stackalloc 32
	.seh_endprologue
	mov	rsi, rcx
	mov	rdi, qword ptr [rcx]
	call	_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h7f6508ba8fc2e31eE
	mov	rcx, qword ptr [rsi + 16]
	mov	r8, qword ptr [rsi + 24]
	mov	rax, rdi
	sub	rax, r8
	cmp	rcx, rax
	jbe	.LBB2_3
	mov	rbx, qword ptr [rsi]
	mov	rax, rdi
	sub	rax, rcx
	sub	r8, rax
	cmp	rax, r8
	setbe	dl
	mov	r9, rbx
	sub	r9, rdi
	cmp	r9, r8
	setb	r9b
	or	r9b, dl
	cmp	r9b, 1
	jne	.LBB2_4
	sub	rbx, rax
	mov	r8, qword ptr [rsi + 8]
	lea	rdx, [r8 + 4*rcx]
	lea	rcx, [r8 + 4*rbx]
	shl	rax, 2
	mov	r8, rax
	call	memmove
	mov	qword ptr [rsi + 16], rbx
.LBB2_3:
	.seh_startepilogue
	add	rsp, 32
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
.LBB2_4:
	mov	rdx, qword ptr [rsi + 8]
	lea	rcx, [rdx + 4*rdi]
	shl	r8, 2
	.seh_startepilogue
	add	rsp, 32
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	jmp	memcpy
	.seh_endproc

	.def	_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$9pop_front17hc2a2256df51a1773E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$9pop_front17hc2a2256df51a1773E,unique,3
	.globl	_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$9pop_front17hc2a2256df51a1773E
	.p2align	4
_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$9pop_front17hc2a2256df51a1773E:
	mov	rax, qword ptr [rcx + 24]
	test	rax, rax
	je	.LBB3_1
	mov	rdx, qword ptr [rcx + 16]
	lea	r8, [rdx + 1]
	mov	r9, qword ptr [rcx]
	xor	r10d, r10d
	cmp	r8, r9
	cmovae	r10, r9
	mov	r8, qword ptr [rcx + 8]
	neg	r10
	lea	r9, [rdx + r10]
	inc	r9
	mov	qword ptr [rcx + 16], r9
	dec	rax
	mov	qword ptr [rcx + 24], rax
	mov	edx, dword ptr [r8 + 4*rdx]
	mov	eax, 1
	ret
.LBB3_1:
	xor	eax, eax
	ret

	.def	_ZN94_$LT$alloc..collections..vec_deque..VecDeque$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h03b91d571146d909E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN94_$LT$alloc..collections..vec_deque..VecDeque$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h03b91d571146d909E,unique,4
	.globl	_ZN94_$LT$alloc..collections..vec_deque..VecDeque$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h03b91d571146d909E
	.p2align	4
_ZN94_$LT$alloc..collections..vec_deque..VecDeque$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h03b91d571146d909E:
	ret

	.section	.rdata,"dr",one_only,anon.962fa589a88b3c3ef2206b64a08e15f7.0.llvm.3800147336620868194,unique,5
	.globl	anon.962fa589a88b3c3ef2206b64a08e15f7.0.llvm.3800147336620868194
anon.962fa589a88b3c3ef2206b64a08e15f7.0.llvm.3800147336620868194:
	.asciz	"C:\\Users\\Lize\\.rustup\\toolchains\\stable-x86_64-pc-windows-msvc\\lib/rustlib/src/rust\\library\\std\\src\\thread\\local.rs"

	.section	.rdata,"dr",one_only,anon.962fa589a88b3c3ef2206b64a08e15f7.1.llvm.3800147336620868194,unique,6
	.globl	anon.962fa589a88b3c3ef2206b64a08e15f7.1.llvm.3800147336620868194
	.p2align	3, 0x0
anon.962fa589a88b3c3ef2206b64a08e15f7.1.llvm.3800147336620868194:
	.quad	anon.962fa589a88b3c3ef2206b64a08e15f7.0.llvm.3800147336620868194
	.asciz	"s\000\000\000\000\000\000\000\337\001\000\000\031\000\000"

	.section	.rdata,"dr",one_only,anon.962fa589a88b3c3ef2206b64a08e15f7.2.llvm.3800147336620868194,unique,7
	.globl	anon.962fa589a88b3c3ef2206b64a08e15f7.2.llvm.3800147336620868194
anon.962fa589a88b3c3ef2206b64a08e15f7.2.llvm.3800147336620868194:
	.asciz	"C:\\Users\\Lize\\.rustup\\toolchains\\stable-x86_64-pc-windows-msvc\\lib/rustlib/src/rust\\library\\alloc\\src\\collections\\vec_deque\\mod.rs"

	.section	.rdata,"dr",one_only,anon.962fa589a88b3c3ef2206b64a08e15f7.3.llvm.3800147336620868194,unique,8
	.globl	anon.962fa589a88b3c3ef2206b64a08e15f7.3.llvm.3800147336620868194
	.p2align	3, 0x0
anon.962fa589a88b3c3ef2206b64a08e15f7.3.llvm.3800147336620868194:
	.quad	anon.962fa589a88b3c3ef2206b64a08e15f7.2.llvm.3800147336620868194
	.asciz	"\202\000\000\000\000\000\000\000\206\006\000\000$\000\000"

