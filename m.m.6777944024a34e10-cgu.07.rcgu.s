	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.07"
	.def	_ZN4core5slice4sort6stable9quicksort9quicksort17heb9965ceb8f83a1dE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core5slice4sort6stable9quicksort9quicksort17heb9965ceb8f83a1dE,unique,0
	.globl	_ZN4core5slice4sort6stable9quicksort9quicksort17heb9965ceb8f83a1dE
	.p2align	4
_ZN4core5slice4sort6stable9quicksort9quicksort17heb9965ceb8f83a1dE:
.seh_proc _ZN4core5slice4sort6stable9quicksort9quicksort17heb9965ceb8f83a1dE
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbp
	.seh_pushreg rbp
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 120
	.seh_stackalloc 120
	.seh_endprologue
	mov	qword ptr [rsp + 72], r9
	mov	rdi, r8
	mov	r15, rdx
	mov	rbx, rcx
	cmp	rdx, 33
	jae	.LBB0_2
.LBB0_66:
	mov	rcx, rbx
.LBB0_67:
	mov	rax, qword ptr [rsp + 240]
	mov	qword ptr [rsp + 32], rax
	mov	rdx, r15
	mov	r8, rdi
	mov	r9, qword ptr [rsp + 72]
	vzeroupper
	call	_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E
	jmp	.LBB0_68
.LBB0_2:
	mov	rax, qword ptr [rsp + 232]
	mov	qword ptr [rsp + 88], rax
	mov	esi, dword ptr [rsp + 224]
	lea	rax, [rdi - 32]
	mov	qword ptr [rsp + 80], rax
	lea	rax, [rdi - 8]
	mov	qword ptr [rsp + 96], rax
.LBB0_3:
	lea	rax, [rbx + 96]
	mov	qword ptr [rsp + 104], rax
	mov	r14, r15
	.p2align	4
.LBB0_4:
	sub	esi, 1
	jb	.LBB0_65
	mov	r9, r14
	shr	r9, 3
	mov	rax, r9
	shl	rax, 5
	add	rax, rbx
	imul	r8, r9, 56
	add	r8, rbx
	cmp	r14, 64
	mov	dword ptr [rsp + 68], esi
	jae	.LBB0_7
	mov	rcx, qword ptr [rbx]
	mov	rdx, qword ptr [rax]
	mov	r9, rcx
	sar	r9, 63
	shr	r9
	xor	r9, rcx
	mov	rcx, rdx
	sar	rcx, 63
	shr	rcx
	xor	rcx, rdx
	cmp	r9, rcx
	setl	dl
	mov	r10, qword ptr [r8]
	mov	r11, r10
	sar	r11, 63
	shr	r11
	xor	r11, r10
	cmp	r9, r11
	setl	r9b
	xor	r9b, dl
	cmp	rcx, r11
	setl	cl
	xor	cl, dl
	cmovne	rax, r8
	test	r9b, r9b
	cmovne	rax, rbx
	jmp	.LBB0_8
	.p2align	4
.LBB0_7:
	mov	rcx, qword ptr [rsp + 240]
	mov	qword ptr [rsp + 32], rcx
	mov	rcx, rbx
	mov	rdx, rax
	vzeroupper
	call	_ZN4core5slice4sort6shared5pivot11median3_rec17h381d72a1d710f631E
.LBB0_8:
	mov	r13, rax
	sub	r13, rbx
	mov	rsi, r13
	shr	rsi, 3
	vmovq	xmm0, qword ptr [rax]
	vmovq	qword ptr [rsp + 112], xmm0
	cmp	qword ptr [rsp + 88], 0
	je	.LBB0_10
	vmovq	rax, xmm0
	mov	rcx, qword ptr [rsp + 88]
	mov	rcx, qword ptr [rcx]
	mov	rdx, rcx
	sar	rdx, 63
	shr	rdx
	xor	rdx, rcx
	mov	rcx, rax
	sar	rcx, 63
	shr	rcx
	xor	rcx, rax
	cmp	rdx, rcx
	jge	.LBB0_38
.LBB0_10:
	cmp	qword ptr [rsp + 72], r14
	jb	.LBB0_70
	lea	rax, [rdi + 8*r14]
	xor	r8d, r8d
	mov	rcx, rbx
	mov	rdx, rsi
	.p2align	4
.LBB0_12:
	mov	r9, rdx
	sub	r9, 3
	mov	r10d, 0
	cmovae	r10, r9
	lea	r9, [rbx + 8*r10]
	cmp	rcx, r9
	jae	.LBB0_15
	mov	r11, qword ptr [rbx + r13]
	mov	r10, r11
	sar	r10, 63
	shr	r10
	xor	r10, r11
	.p2align	4
.LBB0_14:
	mov	r11, qword ptr [rcx]
	mov	r15, r11
	sar	r15, 63
	shr	r15
	xor	r15, r11
	lea	r12, [rax - 8]
	xor	ebp, ebp
	cmp	r15, r10
	setl	bpl
	cmovl	r12, rdi
	mov	qword ptr [r12 + 8*r8], r11
	add	rbp, r8
	mov	r8, qword ptr [rcx + 8]
	mov	r11, r8
	sar	r11, 63
	shr	r11
	xor	r11, r8
	lea	r15, [rax - 16]
	xor	r12d, r12d
	cmp	r11, r10
	setl	r12b
	cmovl	r15, rdi
	mov	qword ptr [r15 + 8*rbp], r8
	add	r12, rbp
	mov	r8, qword ptr [rcx + 16]
	mov	r11, r8
	sar	r11, 63
	shr	r11
	xor	r11, r8
	lea	r15, [rax - 24]
	xor	ebp, ebp
	cmp	r11, r10
	setl	bpl
	cmovl	r15, rdi
	mov	qword ptr [r15 + 8*r12], r8
	add	rbp, r12
	mov	r11, qword ptr [rcx + 24]
	mov	r15, r11
	sar	r15, 63
	shr	r15
	xor	r15, r11
	add	rax, -32
	xor	r8d, r8d
	cmp	r15, r10
	setl	r8b
	mov	r15, rax
	cmovl	r15, rdi
	mov	qword ptr [r15 + 8*rbp], r11
	add	r8, rbp
	add	rcx, 32
	cmp	rcx, r9
	jb	.LBB0_14
.LBB0_15:
	lea	r9, [rbx + 8*rdx]
	cmp	rcx, r9
	jae	.LBB0_19
	mov	r11, qword ptr [rbx + r13]
	mov	r10, r11
	sar	r10, 63
	shr	r10
	xor	r10, r11
	.p2align	4
.LBB0_17:
	mov	r11, qword ptr [rcx]
	mov	r12, r11
	sar	r12, 63
	shr	r12
	xor	r12, r11
	add	rax, -8
	xor	r15d, r15d
	cmp	r12, r10
	setl	r15b
	mov	r12, rax
	cmovl	r12, rdi
	mov	qword ptr [r12 + 8*r8], r11
	add	r15, r8
	add	rcx, 8
	mov	r8, r15
	cmp	rcx, r9
	jb	.LBB0_17
	cmp	rdx, r14
	jne	.LBB0_20
	jmp	.LBB0_21
	.p2align	4
.LBB0_19:
	mov	r15, r8
	cmp	rdx, r14
	je	.LBB0_21
.LBB0_20:
	mov	rdx, qword ptr [rcx]
	mov	qword ptr [rax + 8*r15 - 8], rdx
	add	rax, -8
	add	rcx, 8
	mov	r8, r15
	mov	rdx, r14
	jmp	.LBB0_12
	.p2align	4
.LBB0_21:
	lea	r8, [8*r15]
	mov	rcx, rbx
	mov	rdx, rdi
	vzeroupper
	call	memcpy
	mov	rdx, r14
	sub	rdx, r15
	je	.LBB0_35
	cmp	rdx, 4
	jae	.LBB0_24
	xor	eax, eax
	jmp	.LBB0_33
	.p2align	4
.LBB0_24:
	cmp	rdx, 16
	jae	.LBB0_26
	xor	eax, eax
	jmp	.LBB0_30
.LBB0_26:
	mov	rax, rdx
	and	rax, -16
	mov	rcx, rax
	neg	rcx
	mov	r8, qword ptr [rsp + 104]
	lea	r8, [r8 + 8*r15]
	mov	r9, qword ptr [rsp + 80]
	lea	r9, [r9 + 8*r14]
	xor	r10d, r10d
	.p2align	4
.LBB0_27:
	vpermq	ymm0, ymmword ptr [r9 + 8*r10], 27
	vpermpd	ymm1, ymmword ptr [r9 + 8*r10 - 32], 27
	vpermpd	ymm2, ymmword ptr [r9 + 8*r10 - 64], 27
	vpermpd	ymm3, ymmword ptr [r9 + 8*r10 - 96], 27
	vmovdqu	ymmword ptr [r8 - 96], ymm0
	vmovups	ymmword ptr [r8 - 64], ymm1
	vmovups	ymmword ptr [r8 - 32], ymm2
	vmovups	ymmword ptr [r8], ymm3
	add	r10, -16
	sub	r8, -128
	cmp	rcx, r10
	jne	.LBB0_27
	cmp	rdx, rax
	je	.LBB0_35
	test	dl, 12
	je	.LBB0_33
.LBB0_30:
	mov	rcx, rax
	lea	r8, [rbx + 8*r15]
	mov	rax, rdx
	and	rax, -4
	lea	r10, [8*rcx]
	mov	r9, qword ptr [rsp + 80]
	lea	r9, [r9 + 8*r14]
	sub	r9, r10
	.p2align	4
.LBB0_31:
	vpermq	ymm0, ymmword ptr [r9], 27
	vmovdqu	ymmword ptr [r8 + 8*rcx], ymm0
	add	rcx, 4
	add	r9, -32
	cmp	rax, rcx
	jne	.LBB0_31
	cmp	rdx, rax
	je	.LBB0_35
.LBB0_33:
	lea	rcx, [rax + r15]
	shl	rax, 3
	mov	r8, qword ptr [rsp + 96]
	lea	r8, [r8 + 8*r14]
	sub	r8, rax
	.p2align	4
.LBB0_34:
	mov	rax, qword ptr [r8]
	mov	qword ptr [rbx + 8*rcx], rax
	inc	rcx
	add	r8, -8
	cmp	r14, rcx
	jne	.LBB0_34
.LBB0_35:
	test	r15, r15
	je	.LBB0_38
	cmp	r14, r15
	jb	.LBB0_71
	lea	rcx, [rbx + 8*r15]
	mov	rax, qword ptr [rsp + 240]
	mov	qword ptr [rsp + 48], rax
	lea	rax, [rsp + 112]
	mov	qword ptr [rsp + 40], rax
	mov	esi, dword ptr [rsp + 68]
	mov	dword ptr [rsp + 32], esi
	mov	r8, rdi
	mov	r9, qword ptr [rsp + 72]
	vzeroupper
	call	_ZN4core5slice4sort6stable9quicksort9quicksort17heb9965ceb8f83a1dE
	mov	r14, r15
	cmp	r15, 33
	jae	.LBB0_4
	jmp	.LBB0_66
	.p2align	4
.LBB0_38:
	cmp	qword ptr [rsp + 72], r14
	jb	.LBB0_70
	lea	rax, [rdi + 8*r14]
	xor	edx, edx
	mov	rcx, rbx
	.p2align	4
.LBB0_40:
	mov	r8, rsi
	sub	r8, 3
	mov	r9d, 0
	cmovae	r9, r8
	lea	r8, [rbx + 8*r9]
	cmp	rcx, r8
	jae	.LBB0_43
	mov	r10, qword ptr [rbx + r13]
	mov	r9, r10
	sar	r9, 63
	shr	r9
	xor	r9, r10
	.p2align	4
.LBB0_42:
	mov	r10, qword ptr [rcx]
	mov	r11, r10
	sar	r11, 63
	shr	r11
	xor	r11, r10
	lea	r15, [rax - 8]
	xor	r12d, r12d
	cmp	r9, r11
	setge	r12b
	cmovge	r15, rdi
	mov	qword ptr [r15 + 8*rdx], r10
	add	r12, rdx
	mov	rdx, qword ptr [rcx + 8]
	mov	r10, rdx
	sar	r10, 63
	shr	r10
	xor	r10, rdx
	lea	r11, [rax - 16]
	xor	r15d, r15d
	cmp	r9, r10
	setge	r15b
	cmovge	r11, rdi
	mov	qword ptr [r11 + 8*r12], rdx
	add	r15, r12
	mov	rdx, qword ptr [rcx + 16]
	mov	r10, rdx
	sar	r10, 63
	shr	r10
	xor	r10, rdx
	lea	r11, [rax - 24]
	xor	r12d, r12d
	cmp	r9, r10
	setge	r12b
	cmovge	r11, rdi
	mov	qword ptr [r11 + 8*r15], rdx
	add	r12, r15
	mov	r10, qword ptr [rcx + 24]
	mov	r11, r10
	sar	r11, 63
	shr	r11
	xor	r11, r10
	add	rax, -32
	xor	edx, edx
	cmp	r9, r11
	setge	dl
	mov	r11, rax
	cmovge	r11, rdi
	mov	qword ptr [r11 + 8*r12], r10
	add	rdx, r12
	add	rcx, 32
	cmp	rcx, r8
	jb	.LBB0_42
.LBB0_43:
	lea	r8, [rbx + 8*rsi]
	cmp	rcx, r8
	jae	.LBB0_47
	mov	r10, qword ptr [rbx + r13]
	mov	r9, r10
	sar	r9, 63
	shr	r9
	xor	r9, r10
	.p2align	4
.LBB0_45:
	mov	r10, qword ptr [rcx]
	mov	r11, r10
	sar	r11, 63
	shr	r11
	xor	r11, r10
	add	rax, -8
	xor	r12d, r12d
	cmp	r9, r11
	setge	r12b
	mov	r11, rax
	cmovge	r11, rdi
	mov	qword ptr [r11 + 8*rdx], r10
	add	r12, rdx
	add	rcx, 8
	mov	rdx, r12
	cmp	rcx, r8
	jb	.LBB0_45
	cmp	rsi, r14
	jne	.LBB0_48
	jmp	.LBB0_49
	.p2align	4
.LBB0_47:
	mov	r12, rdx
	cmp	rsi, r14
	je	.LBB0_49
.LBB0_48:
	add	rax, -8
	mov	rdx, qword ptr [rcx]
	mov	qword ptr [rdi + 8*r12], rdx
	inc	r12
	add	rcx, 8
	mov	rdx, r12
	mov	rsi, r14
	jmp	.LBB0_40
	.p2align	4
.LBB0_49:
	lea	r8, [8*r12]
	mov	rcx, rbx
	mov	rdx, rdi
	vzeroupper
	call	memcpy
	mov	r15, r14
	sub	r15, r12
	je	.LBB0_69
	lea	rcx, [rbx + 8*r12]
	cmp	r15, 4
	jae	.LBB0_52
	xor	eax, eax
	mov	esi, dword ptr [rsp + 68]
	jmp	.LBB0_61
.LBB0_52:
	cmp	r15, 16
	mov	esi, dword ptr [rsp + 68]
	jae	.LBB0_54
	xor	eax, eax
	jmp	.LBB0_58
.LBB0_54:
	mov	rax, r15
	and	rax, -16
	mov	rdx, rax
	neg	rdx
	lea	r8, [rbx + 8*r12]
	add	r8, 96
	mov	r9, qword ptr [rsp + 80]
	lea	r9, [r9 + 8*r14]
	xor	r10d, r10d
	.p2align	4
.LBB0_55:
	vpermq	ymm0, ymmword ptr [r9 + 8*r10], 27
	vpermpd	ymm1, ymmword ptr [r9 + 8*r10 - 32], 27
	vpermpd	ymm2, ymmword ptr [r9 + 8*r10 - 64], 27
	vpermpd	ymm3, ymmword ptr [r9 + 8*r10 - 96], 27
	vmovdqu	ymmword ptr [r8 - 96], ymm0
	vmovups	ymmword ptr [r8 - 64], ymm1
	vmovups	ymmword ptr [r8 - 32], ymm2
	vmovups	ymmword ptr [r8], ymm3
	add	r10, -16
	sub	r8, -128
	cmp	rdx, r10
	jne	.LBB0_55
	cmp	r15, rax
	je	.LBB0_63
	test	r15b, 12
	je	.LBB0_61
.LBB0_58:
	mov	rdx, rax
	mov	rax, r15
	and	rax, -4
	lea	r8, [8*rdx]
	mov	r9, qword ptr [rsp + 80]
	sub	r9, r8
	lea	r8, [r9 + 8*r14]
	.p2align	4
.LBB0_59:
	vpermq	ymm0, ymmword ptr [r8], 27
	vmovdqu	ymmword ptr [rcx + 8*rdx], ymm0
	add	rdx, 4
	add	r8, -32
	cmp	rax, rdx
	jne	.LBB0_59
	cmp	r15, rax
	je	.LBB0_63
.LBB0_61:
	lea	rdx, [rax + r12]
	shl	rax, 3
	mov	r8, qword ptr [rsp + 96]
	sub	r8, rax
	lea	rax, [r8 + 8*r14]
	.p2align	4
.LBB0_62:
	mov	r8, qword ptr [rax]
	mov	qword ptr [rbx + 8*rdx], r8
	inc	rdx
	add	rax, -8
	cmp	r14, rdx
	jne	.LBB0_62
.LBB0_63:
	cmp	r14, r12
	jb	.LBB0_72
	mov	rbx, rcx
	mov	eax, 0
	mov	qword ptr [rsp + 88], rax
	cmp	r15, 33
	jae	.LBB0_3
	jmp	.LBB0_67
.LBB0_65:
	mov	rax, qword ptr [rsp + 240]
	mov	qword ptr [rsp + 40], rax
	mov	byte ptr [rsp + 32], 1
	mov	rcx, rbx
	mov	rdx, r14
	mov	r8, rdi
	mov	r9, qword ptr [rsp + 72]
	vzeroupper
	call	_ZN4core5slice4sort6stable5drift4sort17h04c57f3340e3dabaE
.LBB0_68:
	nop
	.seh_startepilogue
	add	rsp, 120
	pop	rbx
	pop	rbp
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	.seh_endepilogue
	ret
.LBB0_69:
	lea	rcx, [rbx + 8*r14]
	xor	r15d, r15d
	jmp	.LBB0_67
.LBB0_70:
	ud2
.LBB0_71:
	lea	rcx, [rip + anon.e45d926d753549e5189f9739f6f367fa.0]
	lea	r8, [rip + anon.e45d926d753549e5189f9739f6f367fa.2]
	mov	edx, 19
	vzeroupper
	call	_ZN4core9panicking9panic_fmt17h6c7e0e35cda2dcf4E
.LBB0_72:
	lea	r9, [rip + anon.e45d926d753549e5189f9739f6f367fa.3]
	mov	rcx, r12
	mov	rdx, r14
	mov	r8, r14
	vzeroupper
	call	_ZN4core5slice5index16slice_index_fail17h8c7481dda8a9beeeE
	int3
	.seh_endproc

	.section	.rdata,"dr",one_only,anon.e45d926d753549e5189f9739f6f367fa.0,unique,1
anon.e45d926d753549e5189f9739f6f367fa.0:
	.ascii	"mid > len"

	.section	.rdata,"dr",one_only,anon.e45d926d753549e5189f9739f6f367fa.1,unique,2
anon.e45d926d753549e5189f9739f6f367fa.1:
	.asciz	"C:\\Users\\Lize\\.rustup\\toolchains\\stable-x86_64-pc-windows-msvc\\lib/rustlib/src/rust\\library\\core\\src\\slice\\sort\\stable\\quicksort.rs"

	.section	.rdata,"dr",one_only,anon.e45d926d753549e5189f9739f6f367fa.2,unique,3
	.p2align	3, 0x0
anon.e45d926d753549e5189f9739f6f367fa.2:
	.quad	anon.e45d926d753549e5189f9739f6f367fa.1
	.asciz	"\203\000\000\000\000\000\000\000J\000\000\000\037\000\000"

	.section	.rdata,"dr",one_only,anon.e45d926d753549e5189f9739f6f367fa.3,unique,4
	.p2align	3, 0x0
anon.e45d926d753549e5189f9739f6f367fa.3:
	.quad	anon.e45d926d753549e5189f9739f6f367fa.1
	.asciz	"\203\000\000\000\000\000\000\000D\000\000\000\027\000\000"

	.globl	_fltused
