	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.04"
	.def	_ZN4core5slice4sort6stable5drift4sort17h04c57f3340e3dabaE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core5slice4sort6stable5drift4sort17h04c57f3340e3dabaE,unique,0
	.globl	_ZN4core5slice4sort6stable5drift4sort17h04c57f3340e3dabaE
	.p2align	4
_ZN4core5slice4sort6stable5drift4sort17h04c57f3340e3dabaE:
.seh_proc _ZN4core5slice4sort6stable5drift4sort17h04c57f3340e3dabaE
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
	sub	rsp, 776
	.seh_stackalloc 776
	.seh_endprologue
	mov	qword ptr [rsp + 72], rcx
	cmp	rdx, 2
	jb	.LBB0_66
	mov	rsi, r8
	mov	r8, rdx
	movabs	rax, 4611686018427387904
	xor	edx, edx
	div	r8
	cmp	rdx, 1
	sbb	rax, -1
	mov	qword ptr [rsp + 144], rax
	cmp	r8, 4097
	mov	qword ptr [rsp + 64], r9
	mov	qword ptr [rsp + 88], r8
	jae	.LBB0_2
	mov	rax, r8
	shr	rax
	sub	r8, rax
	cmp	r8, 64
	mov	eax, 64
	cmovb	rax, r8
	jmp	.LBB0_4
.LBB0_2:
	mov	rcx, r8
	call	_ZN4core5slice4sort6stable5drift11sqrt_approx17h91a52ed72b194351E
	mov	r9, qword ptr [rsp + 64]
.LBB0_4:
	mov	qword ptr [rsp + 80], rax
	mov	rax, qword ptr [rsp + 72]
	lea	rcx, [rax + 32]
	mov	qword ptr [rsp + 136], rcx
	lea	rcx, [rax - 32]
	mov	qword ptr [rsp + 128], rcx
	add	rax, -8
	mov	qword ptr [rsp + 96], rax
	mov	r13d, 1
	xor	r12d, r12d
	xor	edi, edi
	.p2align	4
.LBB0_5:
	mov	r14, qword ptr [rsp + 88]
	mov	rax, qword ptr [rsp + 72]
	lea	rbx, [rax + 8*r12]
	sub	r14, r12
	jbe	.LBB0_6
	cmp	r14, qword ptr [rsp + 80]
	jae	.LBB0_24
.LBB0_22:
	cmp	byte ptr [rsp + 880], 0
	je	.LBB0_23
	cmp	r14, 32
	mov	eax, 32
	cmovae	r14, rax
	mov	rax, qword ptr [rsp + 888]
	mov	qword ptr [rsp + 48], rax
	mov	qword ptr [rsp + 40], 0
	mov	dword ptr [rsp + 32], 0
	mov	rcx, rbx
	mov	rdx, r14
	mov	r8, rsi
	vzeroupper
	call	_ZN4core5slice4sort6stable9quicksort9quicksort17heb9965ceb8f83a1dE
	mov	r9, qword ptr [rsp + 64]
	mov	eax, r14d
	lea	rcx, [2*rax + 1]
	jmp	.LBB0_50
	.p2align	4
.LBB0_6:
	xor	ecx, ecx
	mov	eax, 1
	mov	qword ptr [rsp + 112], rax
	cmp	rdi, 2
	jae	.LBB0_8
	jmp	.LBB0_62
	.p2align	4
.LBB0_24:
	cmp	r14, 2
	jae	.LBB0_26
	lea	rcx, [2*r14 + 1]
	jmp	.LBB0_50
.LBB0_23:
	mov	rax, qword ptr [rsp + 80]
	mov	rcx, r14
	cmp	r14, rax
	cmovae	rcx, rax
	add	rcx, rcx
	jmp	.LBB0_50
.LBB0_26:
	mov	rax, qword ptr [rbx]
	mov	r8, qword ptr [rbx + 8]
	mov	rcx, r8
	sar	rcx, 63
	shr	rcx
	xor	rcx, r8
	mov	rdx, rax
	sar	rdx, 63
	shr	rdx
	xor	rdx, rax
	cmp	rcx, rdx
	jge	.LBB0_27
	mov	eax, 2
	cmp	r14, 2
	jne	.LBB0_33
	mov	ecx, 1
	cmp	rcx, 8
	jae	.LBB0_46
.LBB0_43:
	xor	edx, edx
	jmp	.LBB0_44
	.p2align	4
.LBB0_33:
	mov	r11, r8
	sar	r11, 63
	shr	r11
	xor	r11, r8
	mov	r8, qword ptr [rbx + 8*rax]
	mov	r10, r8
	sar	r10, 63
	shr	r10
	xor	r10, r8
	cmp	r10, r11
	jge	.LBB0_36
	inc	rax
	cmp	r14, rax
	jne	.LBB0_33
	jmp	.LBB0_35
.LBB0_27:
	mov	r10d, 2
	cmp	r14, 2
	je	.LBB0_39
	mov	eax, 2
	.p2align	4
.LBB0_29:
	mov	r11, r8
	sar	r11, 63
	shr	r11
	xor	r11, r8
	mov	r8, qword ptr [rbx + 8*rax]
	mov	r10, r8
	sar	r10, 63
	shr	r10
	xor	r10, r8
	cmp	r10, r11
	jl	.LBB0_36
	inc	rax
	cmp	r14, rax
	jne	.LBB0_29
.LBB0_35:
	mov	rax, r14
.LBB0_36:
	cmp	rax, qword ptr [rsp + 80]
	jb	.LBB0_22
	cmp	rcx, rdx
	jge	.LBB0_38
	mov	r10d, 1
	cmp	rax, 2
	jb	.LBB0_39
	mov	rcx, rax
	shr	rcx
	cmp	rcx, 8
	jb	.LBB0_43
.LBB0_46:
	mov	rdx, rcx
	and	rdx, -8
	mov	r8, rdx
	neg	r8
	mov	r9, qword ptr [rsp + 136]
	lea	r9, [r9 + 8*r12]
	lea	r10, [8*rax]
	lea	r10, [r10 + 8*r12]
	add	r10, qword ptr [rsp + 128]
	xor	r11d, r11d
	.p2align	4
.LBB0_47:
	vpermpd	ymm0, ymmword ptr [r10 + 8*r11], 27
	vpermpd	ymm1, ymmword ptr [r10 + 8*r11 - 32], 27
	vpermpd	ymm2, ymmword ptr [r9 - 32], 27
	vmovups	ymmword ptr [r9 - 32], ymm0
	vpermpd	ymm0, ymmword ptr [r9], 27
	vmovups	ymmword ptr [r9], ymm1
	vmovups	ymmword ptr [r10 + 8*r11], ymm2
	vmovups	ymmword ptr [r10 + 8*r11 - 32], ymm0
	add	r11, -8
	add	r9, 64
	cmp	r8, r11
	jne	.LBB0_47
	cmp	rcx, rdx
	mov	r9, qword ptr [rsp + 64]
	je	.LBB0_38
.LBB0_44:
	neg	rcx
	mov	r8, rdx
	neg	r8
	lea	r10, [8*r12]
	shl	rdx, 3
	lea	rdx, [rdx + 8*r12]
	add	rdx, qword ptr [rsp + 72]
	lea	r11, [r10 + 8*rax]
	add	r11, qword ptr [rsp + 96]
	.p2align	4
.LBB0_45:
	vmovsd	xmm0, qword ptr [rdx]
	mov	r10, qword ptr [r11 + 8*r8]
	mov	qword ptr [rdx], r10
	vmovsd	qword ptr [r11 + 8*r8], xmm0
	dec	r8
	add	rdx, 8
	cmp	rcx, r8
	jne	.LBB0_45
.LBB0_38:
	mov	r10, rax
.LBB0_39:
	lea	rcx, [2*r10 + 1]
	.p2align	4
.LBB0_50:
	mov	rax, r13
	shr	rax
	mov	qword ptr [rsp + 112], rcx
	shr	rcx
	lea	rdx, [r12 + r12]
	sub	rdx, rax
	lea	rax, [rcx + 2*r12]
	mov	rcx, qword ptr [rsp + 144]
	imul	rdx, rcx
	imul	rax, rcx
	xor	rax, rdx
	xor	ecx, ecx
	lzcnt	rcx, rax
	cmp	rdi, 2
	jb	.LBB0_62
.LBB0_8:
	mov	rax, qword ptr [rsp + 96]
	lea	rax, [rax + 8*r12]
	mov	qword ptr [rsp + 152], rax
	mov	qword ptr [rsp + 168], r12
	mov	qword ptr [rsp + 160], rbx
	mov	qword ptr [rsp + 120], rcx
	jmp	.LBB0_9
.LBB0_54:
	mov	r12, r13
	mov	rdx, rbx
.LBB0_55:
	sub	r8, rdx
	mov	rcx, r12
	call	memcpy
	mov	r9, qword ptr [rsp + 64]
	mov	rcx, qword ptr [rsp + 120]
.LBB0_56:
	lea	r13, [2*rbp + 1]
	mov	r12, qword ptr [rsp + 168]
	cmp	rdi, 1
	mov	rsi, r14
	jbe	.LBB0_61
.LBB0_9:
	cmp	byte ptr [rsp + rdi + 181], cl
	jb	.LBB0_62
	mov	r14, rsi
	dec	rdi
	mov	rsi, qword ptr [rsp + 8*rdi + 248]
	mov	r15, rsi
	shr	r15
	mov	rbx, r13
	shr	rbx
	lea	rbp, [r15 + rbx]
	cmp	rbp, r9
	ja	.LBB0_12
	mov	eax, esi
	or	eax, r13d
	and	eax, 1
	jne	.LBB0_12
	add	rbp, rbp
	mov	r13, rbp
	cmp	rdi, 1
	mov	rsi, r14
	ja	.LBB0_9
	jmp	.LBB0_61
	.p2align	4
.LBB0_12:
	mov	rax, r12
	sub	rax, rbp
	mov	rcx, qword ptr [rsp + 72]
	lea	r12, [rcx + 8*rax]
	test	sil, 1
	je	.LBB0_51
	test	r13b, 1
	je	.LBB0_58
.LBB0_14:
	cmp	r13, 2
	mov	rcx, qword ptr [rsp + 120]
	jae	.LBB0_15
	jmp	.LBB0_56
	.p2align	4
.LBB0_51:
	mov	rax, r15
	or	rax, 1
	lzcnt	rax, rax
	add	eax, eax
	xor	eax, 126
	mov	rcx, qword ptr [rsp + 888]
	mov	qword ptr [rsp + 48], rcx
	mov	dword ptr [rsp + 32], eax
	mov	qword ptr [rsp + 40], 0
	mov	rcx, r12
	mov	rdx, r15
	mov	r8, r14
	vzeroupper
	call	_ZN4core5slice4sort6stable9quicksort9quicksort17heb9965ceb8f83a1dE
	mov	r9, qword ptr [rsp + 64]
	test	r13b, 1
	jne	.LBB0_14
.LBB0_58:
	lea	rcx, [r12 + 8*r15]
	mov	rax, rbx
	or	rax, 1
	lzcnt	rax, rax
	add	eax, eax
	xor	eax, 126
	mov	rdx, qword ptr [rsp + 888]
	mov	qword ptr [rsp + 48], rdx
	mov	dword ptr [rsp + 32], eax
	mov	qword ptr [rsp + 40], 0
	mov	rdx, rbx
	mov	r8, r14
	vzeroupper
	call	_ZN4core5slice4sort6stable9quicksort9quicksort17heb9965ceb8f83a1dE
	mov	r9, qword ptr [rsp + 64]
	cmp	r13, 2
	mov	rcx, qword ptr [rsp + 120]
	jb	.LBB0_56
.LBB0_15:
	cmp	rsi, 2
	jb	.LBB0_56
	cmp	rbx, r15
	mov	rsi, r15
	cmovb	rsi, rbx
	cmp	r9, rsi
	jb	.LBB0_56
	mov	qword ptr [rsp + 104], rdi
	lea	r13, [r12 + 8*r15]
	cmp	r15, rbx
	mov	rdx, r12
	cmova	rdx, r13
	lea	r8, [8*rsi]
	mov	rdi, r14
	mov	rcx, r14
	vzeroupper
	call	memcpy
	lea	r8, [r14 + 8*rsi]
	cmp	r15, rbx
	jbe	.LBB0_18
	mov	rax, qword ptr [rsp + 152]
	mov	rbx, rdi
	mov	rdi, qword ptr [rsp + 104]
	.p2align	4
.LBB0_53:
	mov	rcx, qword ptr [r8 - 8]
	mov	rdx, qword ptr [r13 - 8]
	mov	r9, rcx
	sar	r9, 63
	shr	r9
	xor	r9, rcx
	mov	r10, rdx
	sar	r10, 63
	shr	r10
	xor	r10, rdx
	xor	r11d, r11d
	xor	esi, esi
	cmp	r9, r10
	setl	r11b
	setge	sil
	cmovl	rcx, rdx
	mov	qword ptr [rax], rcx
	lea	r13, [r13 + 8*rsi - 8]
	lea	r8, [r8 + 8*r11]
	add	r8, -8
	cmp	r13, r12
	je	.LBB0_54
	add	rax, -8
	cmp	r8, rbx
	jne	.LBB0_53
	jmp	.LBB0_54
.LBB0_18:
	mov	rdx, rdi
	mov	rdi, qword ptr [rsp + 104]
	mov	rbx, qword ptr [rsp + 160]
	.p2align	4
.LBB0_19:
	mov	r9, qword ptr [r13]
	mov	r10, qword ptr [rdx]
	mov	rcx, r9
	sar	rcx, 63
	shr	rcx
	xor	rcx, r9
	mov	r11, r10
	sar	r11, 63
	shr	r11
	xor	r11, r10
	xor	eax, eax
	xor	esi, esi
	cmp	rcx, r11
	setl	cl
	setge	sil
	cmovl	r10, r9
	mov	qword ptr [r12], r10
	lea	rdx, [rdx + 8*rsi]
	add	r12, 8
	cmp	rdx, r8
	je	.LBB0_55
	mov	al, cl
	lea	r13, [r13 + 8*rax]
	cmp	r13, rbx
	jne	.LBB0_19
	jmp	.LBB0_55
	.p2align	4
.LBB0_61:
	mov	edi, 1
.LBB0_62:
	mov	qword ptr [rsp + 8*rdi + 248], r13
	mov	byte ptr [rsp + rdi + 182], cl
	cmp	qword ptr [rsp + 88], r12
	mov	rcx, qword ptr [rsp + 112]
	jbe	.LBB0_64
	inc	rdi
	mov	rax, rcx
	shr	rax
	add	r12, rax
	mov	r13, rcx
	jmp	.LBB0_5
.LBB0_64:
	test	r13b, 1
	jne	.LBB0_66
	mov	rdx, qword ptr [rsp + 88]
	mov	rax, rdx
	or	rax, 1
	lzcnt	rax, rax
	add	eax, eax
	xor	eax, 126
	mov	rcx, qword ptr [rsp + 888]
	mov	qword ptr [rsp + 48], rcx
	mov	dword ptr [rsp + 32], eax
	mov	qword ptr [rsp + 40], 0
	mov	rcx, qword ptr [rsp + 72]
	mov	r8, rsi
	vzeroupper
	call	_ZN4core5slice4sort6stable9quicksort9quicksort17heb9965ceb8f83a1dE
.LBB0_66:
	nop
	.seh_startepilogue
	add	rsp, 776
	pop	rbx
	pop	rbp
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	.seh_endepilogue
	vzeroupper
	ret
	.seh_endproc

	.globl	_fltused
