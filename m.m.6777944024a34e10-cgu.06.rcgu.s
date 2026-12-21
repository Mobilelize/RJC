	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.06"
	.def	_ZN4core5slice4sort6shared9smallsort12sort8_stable17h73df1b9f23dd18aeE;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core5slice4sort6shared9smallsort12sort8_stable17h73df1b9f23dd18aeE,unique,0
	.p2align	4
_ZN4core5slice4sort6shared9smallsort12sort8_stable17h73df1b9f23dd18aeE:
.seh_proc _ZN4core5slice4sort6shared9smallsort12sort8_stable17h73df1b9f23dd18aeE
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
	sub	rsp, 56
	.seh_stackalloc 56
	.seh_endprologue
	mov	r9, r8
	vpxor	xmm0, xmm0, xmm0
	vmovdqu	xmm1, xmmword ptr [rcx]
	vmovdqu	xmm2, xmmword ptr [rcx + 16]
	vpcmpgtq	xmm3, xmm0, xmm1
	vpsrlq	xmm3, xmm3, 1
	vpxor	xmm1, xmm3, xmm1
	vpshufd	xmm3, xmm1, 238
	vpcmpgtq	xmm1, xmm1, xmm3
	vmovq	rax, xmm1
	vpcmpgtq	xmm1, xmm0, xmm2
	vpsrlq	xmm1, xmm1, 1
	vpxor	xmm1, xmm1, xmm2
	vpshufd	xmm2, xmm1, 238
	vpcmpgtq	xmm1, xmm1, xmm2
	mov	r10d, eax
	and	r10d, 1
	not	al
	movzx	esi, al
	and	esi, 1
	lea	rax, [rcx + 8*rsi]
	mov	qword ptr [rsp + 48], rax
	vmovd	r14d, xmm1
	mov	edi, 2
	sub	edi, r14d
	and	r14d, 1
	xor	r14d, 3
	mov	rbx, qword ptr [rcx + 8*rdi]
	mov	rax, qword ptr [rcx + 8*r10]
	mov	qword ptr [rsp + 40], rax
	mov	r12, rbx
	sar	r12, 63
	shr	r12
	xor	r12, rbx
	mov	r13, rax
	sar	r13, 63
	shr	r13
	xor	r13, rax
	mov	rax, qword ptr [rcx + 8*r14]
	mov	r15, qword ptr [rcx + 8*rsi]
	mov	rbp, rax
	sar	rbp, 63
	shr	rbp
	xor	rbp, rax
	mov	rax, r15
	sar	rax, 63
	shr	rax
	xor	rax, r15
	cmp	r12, r13
	mov	r11d, edi
	cmovl	r11d, esi
	cmp	rbp, rax
	mov	r8d, 2
	lea	r15, [rcx + 8*r14]
	cmovge	edi, esi
	cmovl	r11d, r14d
	cmovl	r15, qword ptr [rsp + 48]
	cmp	r12, r13
	lea	rsi, [rcx + 8*r11]
	cmovl	edi, r10d
	mov	r10, qword ptr [rcx + 8*r11]
	lea	r11, [rcx + 8*rdi]
	mov	rax, qword ptr [rsp + 40]
	cmovl	rax, rbx
	mov	qword ptr [rsp + 40], rax
	mov	rdi, qword ptr [rcx + 8*rdi]
	mov	rbx, r10
	sar	rbx, 63
	shr	rbx
	xor	rbx, r10
	mov	r10, rdi
	sar	r10, 63
	shr	r10
	xor	r10, rdi
	cmp	rbx, r10
	mov	qword ptr [r9], rax
	mov	r10, r11
	cmovl	r10, rsi
	mov	r10, qword ptr [r10]
	mov	qword ptr [r9 + 8], r10
	cmovl	rsi, r11
	mov	r10, qword ptr [rsi]
	mov	qword ptr [r9 + 16], r10
	mov	r10, qword ptr [r15]
	mov	qword ptr [r9 + 24], r10
	vmovdqu	xmm1, xmmword ptr [rcx + 32]
	vmovdqu	xmm2, xmmword ptr [rcx + 48]
	vpcmpgtq	xmm3, xmm0, xmm1
	vpsrlq	xmm3, xmm3, 1
	vpxor	xmm1, xmm3, xmm1
	vpshufd	xmm3, xmm1, 238
	vpcmpgtq	xmm1, xmm1, xmm3
	vmovq	r11, xmm1
	vpcmpgtq	xmm0, xmm0, xmm2
	vpsrlq	xmm0, xmm0, 1
	vpxor	xmm0, xmm0, xmm2
	vpshufd	xmm1, xmm0, 238
	vpcmpgtq	xmm0, xmm0, xmm1
	mov	esi, r11d
	and	esi, 1
	not	r11b
	movzx	ebx, r11b
	and	ebx, 1
	vmovd	r14d, xmm0
	sub	r8d, r14d
	and	r14d, 1
	xor	r14d, 3
	mov	rdi, qword ptr [rcx + 8*r8 + 32]
	mov	r11, qword ptr [rcx + 8*rsi + 32]
	mov	r15, rdi
	sar	r15, 63
	shr	r15
	xor	r15, rdi
	mov	r12, qword ptr [rcx + 8*r14 + 32]
	mov	r13, qword ptr [rcx + 8*rbx + 32]
	mov	rbp, r12
	sar	rbp, 63
	shr	rbp
	xor	rbp, r12
	mov	r12, r13
	sar	r12, 63
	shr	r12
	xor	r12, r13
	mov	r13, r11
	sar	r13, 63
	shr	r13
	xor	r13, r11
	cmp	r15, r13
	mov	eax, r8d
	cmovl	eax, ebx
	cmp	rbp, r12
	lea	r12, [rcx + 8*rbx + 32]
	cmovge	r8d, ebx
	lea	rbx, [rcx + 8*r14 + 32]
	cmovl	eax, r14d
	cmovl	rbx, r12
	cmp	r15, r13
	lea	r14, [rcx + 8*rax + 32]
	mov	r15, qword ptr [rcx + 8*rax + 32]
	cmovl	r8d, esi
	lea	rsi, [rcx + 8*r8 + 32]
	mov	rcx, qword ptr [rcx + 8*r8 + 32]
	cmovl	r11, rdi
	lea	rax, [r9 + 24]
	mov	r8, r15
	sar	r8, 63
	shr	r8
	xor	r8, r15
	mov	rdi, rcx
	sar	rdi, 63
	shr	rdi
	xor	rdi, rcx
	cmp	r8, rdi
	mov	rcx, rsi
	cmovl	rcx, r14
	mov	qword ptr [r9 + 32], r11
	mov	rcx, qword ptr [rcx]
	cmovl	r14, rsi
	mov	qword ptr [r9 + 40], rcx
	mov	rcx, qword ptr [r14]
	mov	qword ptr [r9 + 48], rcx
	lea	rcx, [r9 + 56]
	mov	r14, qword ptr [rbx]
	mov	qword ptr [r9 + 56], r14
	mov	r8, r11
	sar	r8, 63
	shr	r8
	xor	r8, r11
	mov	rdi, qword ptr [rsp + 40]
	mov	rsi, rdi
	sar	rsi, 63
	shr	rsi
	xor	rsi, rdi
	mov	r15, rdi
	xor	edi, edi
	xor	ebx, ebx
	cmp	r8, rsi
	setge	dil
	setl	bl
	cmovge	r11, r15
	mov	qword ptr [rdx], r11
	lea	r11, [r9 + 8*rbx]
	add	r11, 32
	lea	rsi, [r9 + 8*rdi]
	mov	r8, r14
	sar	r8, 63
	shr	r8
	xor	r8, r14
	mov	r15, r10
	sar	r15, 63
	shr	r15
	xor	r15, r10
	xor	r12d, r12d
	xor	r13d, r13d
	cmp	r8, r15
	setl	r12b
	setge	r13b
	cmovl	r14, r10
	mov	qword ptr [rdx + 56], r14
	shl	r13d, 3
	sub	rcx, r13
	shl	r12d, 3
	sub	rax, r12
	mov	r8, qword ptr [r9 + 8*rbx + 32]
	mov	r9, qword ptr [r9 + 8*rdi]
	mov	rbx, r8
	sar	rbx, 63
	shr	rbx
	xor	rbx, r8
	mov	r14, r9
	sar	r14, 63
	shr	r14
	xor	r14, r9
	xor	r10d, r10d
	xor	edi, edi
	cmp	rbx, r14
	setge	r10b
	setl	dil
	cmovl	r9, r8
	mov	qword ptr [rdx + 8], r9
	lea	r8, [r11 + 8*rdi]
	lea	r9, [rsi + 8*r10]
	mov	rbx, qword ptr [rcx]
	mov	r14, qword ptr [rax]
	mov	r15, rbx
	sar	r15, 63
	shr	r15
	xor	r15, rbx
	mov	r12, r14
	sar	r12, 63
	shr	r12
	xor	r12, r14
	xor	r13d, r13d
	xor	ebp, ebp
	cmp	r15, r12
	setl	r13b
	cmovl	rbx, r14
	setge	bpl
	mov	qword ptr [rdx + 48], rbx
	shl	ebp, 3
	sub	rcx, rbp
	shl	r13d, 3
	sub	rax, r13
	mov	rdi, qword ptr [r11 + 8*rdi]
	mov	rsi, qword ptr [rsi + 8*r10]
	mov	rbx, rdi
	sar	rbx, 63
	shr	rbx
	xor	rbx, rdi
	mov	r14, rsi
	sar	r14, 63
	shr	r14
	xor	r14, rsi
	xor	r11d, r11d
	xor	r10d, r10d
	cmp	rbx, r14
	setge	r11b
	cmovl	rsi, rdi
	setl	r10b
	mov	qword ptr [rdx + 16], rsi
	mov	rsi, qword ptr [rcx]
	mov	rdi, qword ptr [rax]
	mov	rbx, rsi
	sar	rbx, 63
	shr	rbx
	xor	rbx, rsi
	mov	r14, rdi
	sar	r14, 63
	shr	r14
	xor	r14, rdi
	xor	r15d, r15d
	xor	r12d, r12d
	cmp	rbx, r14
	setl	r15b
	cmovl	rsi, rdi
	setge	r12b
	mov	qword ptr [rdx + 40], rsi
	shl	r12d, 3
	sub	rcx, r12
	shl	r15d, 3
	sub	rax, r15
	mov	qword ptr [rsp + 40], r8
	mov	rbx, qword ptr [r8 + 8*r10]
	mov	r14, qword ptr [r9 + 8*r11]
	mov	r15, rbx
	sar	r15, 63
	shr	r15
	xor	r15, rbx
	mov	r12, r14
	sar	r12, 63
	shr	r12
	xor	r12, r14
	xor	edi, edi
	xor	esi, esi
	cmp	r15, r12
	setge	dil
	cmovl	r14, rbx
	setl	bl
	mov	qword ptr [rdx + 24], r14
	mov	r15, qword ptr [rcx]
	mov	r12, qword ptr [rax]
	mov	r13, r15
	sar	r13, 63
	shr	r13
	xor	r13, r15
	mov	rbp, r12
	sar	rbp, 63
	shr	rbp
	xor	rbp, r12
	xor	r8d, r8d
	xor	r14d, r14d
	cmp	r13, rbp
	cmovl	r15, r12
	mov	qword ptr [rdx + 32], r15
	lea	rdx, [r9 + 8*r11]
	lea	r9, [rdx + 8*rdi]
	setl	r8b
	setge	dl
	shl	r8d, 3
	sub	rax, r8
	add	rax, 8
	cmp	r9, rax
	jne	.LBB0_3
	mov	rax, qword ptr [rsp + 40]
	lea	rax, [rax + 8*r10]
	mov	sil, bl
	lea	rax, [rax + 8*rsi]
	mov	r14b, dl
	shl	r14d, 3
	sub	rcx, r14
	add	rcx, 8
	cmp	rax, rcx
	jne	.LBB0_3
	.seh_startepilogue
	add	rsp, 56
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
.LBB0_3:
	call	_ZN4core5slice4sort6shared9smallsort22panic_on_ord_violation17h0f496a2e0d3034b7E
	int3
	.seh_endproc

	.def	_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E,unique,1
	.globl	_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E
	.p2align	4
_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E:
.Lfunc_begin0:
.seh_proc _ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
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
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 104
	.seh_stackalloc 104
	lea	rbp, [rsp + 96]
	.seh_setframe rbp, 96
	.seh_endprologue
	mov	qword ptr [rbp], -2
	cmp	rdx, 2
	jb	.LBB1_31
	mov	r15, rdx
	lea	rax, [rdx + 16]
	cmp	r9, rax
	jb	.LBB1_29
	mov	r12, r8
	mov	r13, rcx
	mov	rbx, r15
	shr	rbx
	cmp	r15, 15
	mov	qword ptr [rbp - 40], r8
	mov	qword ptr [rbp - 24], rcx
	mov	qword ptr [rbp - 8], rbx
	mov	qword ptr [rbp - 16], r15
	jbe	.LBB1_3
	lea	r8, [r12 + 8*r15]
	mov	rcx, r13
	mov	rdx, r12
	call	_ZN4core5slice4sort6shared9smallsort12sort8_stable17h73df1b9f23dd18aeE
	lea	rcx, [8*rbx]
	add	rcx, r13
	lea	rdx, [r12 + 8*rbx]
	lea	r8, [r12 + 8*r15]
	add	r8, 64
	call	_ZN4core5slice4sort6shared9smallsort12sort8_stable17h73df1b9f23dd18aeE
	mov	ecx, 8
	mov	rdx, r15
	sub	rdx, rbx
	cmp	rcx, rbx
	jb	.LBB1_7
	jmp	.LBB1_12
.LBB1_3:
	cmp	r15, 7
	jbe	.LBB1_5
	vpxor	xmm0, xmm0, xmm0
	vmovdqu	xmm1, xmmword ptr [r13]
	vmovdqu	xmm2, xmmword ptr [r13 + 16]
	vpcmpgtq	xmm3, xmm0, xmm1
	vpsrlq	xmm3, xmm3, 1
	vpxor	xmm1, xmm3, xmm1
	vpshufd	xmm3, xmm1, 238
	vpcmpgtq	xmm1, xmm1, xmm3
	vmovq	rax, xmm1
	vpcmpgtq	xmm1, xmm0, xmm2
	vpsrlq	xmm1, xmm1, 1
	vpxor	xmm1, xmm1, xmm2
	vpshufd	xmm2, xmm1, 238
	vpcmpgtq	xmm1, xmm1, xmm2
	mov	r10d, eax
	and	r10d, 1
	not	al
	movzx	edx, al
	and	edx, 1
	vmovd	r11d, xmm1
	mov	r9d, 2
	sub	r9d, r11d
	and	r11d, 1
	xor	r11d, 3
	mov	rsi, qword ptr [r13 + 8*r9]
	mov	r8, qword ptr [r13 + 8*r10]
	mov	rdi, rsi
	sar	rdi, 63
	shr	rdi
	xor	rdi, rsi
	mov	rax, r8
	sar	rax, 63
	shr	rax
	xor	rax, r8
	mov	rcx, qword ptr [r13 + 8*r11]
	mov	rbx, qword ptr [r13 + 8*rdx]
	mov	r14, rcx
	sar	r14, 63
	shr	r14
	xor	r14, rcx
	mov	r15, rbx
	sar	r15, 63
	shr	r15
	xor	r15, rbx
	cmp	rdi, rax
	mov	r12d, r9d
	cmovl	r12d, edx
	cmp	r14, r15
	cmovge	r9d, edx
	cmovl	r12d, r11d
	cmovl	rcx, rbx
	mov	qword ptr [rbp - 32], rcx
	cmp	rdi, rax
	mov	rcx, qword ptr [r13 + 8*r12]
	cmovl	r9d, r10d
	mov	rax, qword ptr [r13 + 8*r9]
	cmovl	r8, rsi
	mov	qword ptr [rbp - 64], r8
	mov	r8, rcx
	sar	r8, 63
	shr	r8
	xor	r8, rcx
	mov	r9, rax
	sar	r9, 63
	shr	r9
	xor	r9, rax
	cmp	r8, r9
	mov	rdx, rax
	cmovl	rdx, rcx
	mov	qword ptr [rbp - 56], rdx
	mov	edx, 2
	cmovl	rcx, rax
	mov	qword ptr [rbp - 48], rcx
	mov	rax, qword ptr [rbp - 8]
	lea	rdi, [r13 + 8*rax]
	mov	rax, qword ptr [rbp - 8]
	vmovdqu	xmm1, xmmword ptr [r13 + 8*rax]
	mov	rax, qword ptr [rbp - 8]
	vmovdqu	xmm2, xmmword ptr [r13 + 8*rax + 16]
	vpcmpgtq	xmm3, xmm0, xmm1
	vpsrlq	xmm3, xmm3, 1
	vpxor	xmm1, xmm3, xmm1
	vpshufd	xmm3, xmm1, 238
	vpcmpgtq	xmm1, xmm1, xmm3
	vmovq	rax, xmm1
	vpcmpgtq	xmm0, xmm0, xmm2
	vpsrlq	xmm0, xmm0, 1
	vpxor	xmm0, xmm0, xmm2
	vpshufd	xmm1, xmm0, 238
	vpcmpgtq	xmm0, xmm0, xmm1
	mov	r14d, eax
	and	r14d, 1
	not	al
	movzx	r15d, al
	and	r15d, 1
	vmovd	r12d, xmm0
	sub	edx, r12d
	and	r12d, 1
	xor	r12d, 3
	mov	rsi, qword ptr [rdi + 8*rdx]
	mov	r10, qword ptr [rdi + 8*r14]
	mov	r13, rsi
	sar	r13, 63
	shr	r13
	xor	r13, rsi
	mov	r11, r10
	sar	r11, 63
	shr	r11
	xor	r11, r10
	mov	r8, qword ptr [rdi + 8*r12]
	mov	rbx, r8
	sar	rbx, 63
	shr	rbx
	xor	rbx, r8
	mov	rcx, qword ptr [rdi + 8*r15]
	mov	rax, rcx
	sar	rax, 63
	shr	rax
	xor	rax, rcx
	cmp	r13, r11
	mov	r9d, edx
	cmovl	r9d, r15d
	cmp	rbx, rax
	mov	rbx, qword ptr [rbp - 8]
	cmovge	edx, r15d
	mov	r15, qword ptr [rbp - 16]
	cmovl	r9d, r12d
	mov	r12, qword ptr [rbp - 40]
	cmovl	r8, rcx
	cmp	r13, r11
	mov	r13, qword ptr [rbp - 24]
	cmovl	edx, r14d
	mov	r11, qword ptr [rdi + 8*r9]
	mov	rax, qword ptr [rdi + 8*rdx]
	cmovl	r10, rsi
	mov	rcx, r11
	sar	rcx, 63
	shr	rcx
	xor	rcx, r11
	mov	rdx, rax
	sar	rdx, 63
	shr	rdx
	xor	rdx, rax
	cmp	rcx, rdx
	mov	rcx, qword ptr [rbp - 64]
	mov	qword ptr [r12], rcx
	mov	rcx, qword ptr [rbp - 56]
	mov	qword ptr [r12 + 8], rcx
	mov	rcx, qword ptr [rbp - 48]
	mov	qword ptr [r12 + 16], rcx
	mov	rcx, qword ptr [rbp - 32]
	mov	qword ptr [r12 + 24], rcx
	mov	qword ptr [r12 + 8*rbx], r10
	mov	rcx, rax
	cmovl	rcx, r11
	cmovl	r11, rax
	mov	qword ptr [r12 + 8*rbx + 8], rcx
	mov	qword ptr [r12 + 8*rbx + 16], r11
	mov	qword ptr [r12 + 8*rbx + 24], r8
	mov	ecx, 4
	mov	rdx, r15
	sub	rdx, rbx
	cmp	rcx, rbx
	jb	.LBB1_7
	jmp	.LBB1_12
.LBB1_5:
	mov	rax, qword ptr [r13]
	mov	qword ptr [r12], rax
	mov	rax, qword ptr [r13 + 8*rbx]
	mov	qword ptr [r12 + 8*rbx], rax
	mov	ecx, 1
	mov	rdx, r15
	sub	rdx, rbx
	cmp	rcx, rbx
	jae	.LBB1_12
.LBB1_7:
	lea	eax, [8*rcx]
	mov	r8, rcx
	jmp	.LBB1_8
	.p2align	4
.LBB1_11:
	mov	rdi, r12
.LBB1_34:
	mov	qword ptr [rdi], r9
.LBB1_35:
	inc	r8
	add	rax, 8
	cmp	r8, rbx
	je	.LBB1_12
.LBB1_8:
	mov	r9, qword ptr [r13 + 8*r8]
	mov	qword ptr [r12 + 8*r8], r9
	mov	r11, qword ptr [r12 + 8*r8 - 8]
	mov	r10, r9
	sar	r10, 63
	shr	r10
	xor	r10, r9
	mov	rsi, r11
	sar	rsi, 63
	shr	rsi
	xor	rsi, r11
	cmp	r10, rsi
	jge	.LBB1_35
	mov	rdi, rax
	.p2align	4
.LBB1_10:
	mov	qword ptr [r12 + rdi], r11
	cmp	rdi, 8
	je	.LBB1_11
	mov	r11, qword ptr [r12 + rdi - 16]
	mov	rsi, r11
	sar	rsi, 63
	shr	rsi
	xor	rsi, r11
	add	rdi, -8
	cmp	r10, rsi
	jl	.LBB1_10
	add	rdi, r12
	jmp	.LBB1_34
.LBB1_12:
	lea	rax, [r12 + 8*rbx]
	cmp	rcx, rdx
	jae	.LBB1_22
	mov	r8, qword ptr [rbp - 8]
	lea	r8, [8*r8]
	add	r8, r13
	lea	r9d, [8*rcx]
	jmp	.LBB1_14
	.p2align	4
.LBB1_17:
	mov	rbx, rax
.LBB1_20:
	mov	qword ptr [rbx], r10
.LBB1_21:
	inc	rcx
	add	r9, 8
	cmp	rcx, rdx
	je	.LBB1_22
.LBB1_14:
	mov	r10, qword ptr [r8 + 8*rcx]
	mov	qword ptr [rax + 8*rcx], r10
	mov	rdi, qword ptr [rax + 8*rcx - 8]
	mov	r11, r10
	sar	r11, 63
	shr	r11
	xor	r11, r10
	mov	rbx, rdi
	sar	rbx, 63
	shr	rbx
	xor	rbx, rdi
	cmp	r11, rbx
	jge	.LBB1_21
	mov	rbx, r9
	.p2align	4
.LBB1_16:
	mov	qword ptr [rax + rbx], rdi
	cmp	rbx, 8
	je	.LBB1_17
	mov	rdi, qword ptr [rax + rbx - 16]
	mov	r14, rdi
	sar	r14, 63
	shr	r14
	xor	r14, rdi
	add	rbx, -8
	cmp	r11, r14
	jl	.LBB1_16
	add	rbx, rax
	jmp	.LBB1_20
.LBB1_22:
	lea	r9, [r15 - 1]
	lea	r13, [r12 + 8*r15]
	add	r13, -8
	lea	rdx, [rax - 8]
	xor	r10d, r10d
	mov	r8, r12
	.p2align	4
.LBB1_23:
	mov	qword ptr [rbp - 32], r10
	mov	r11, qword ptr [rax]
	mov	r14, qword ptr [r8]
	mov	r15, r11
	sar	r15, 63
	shr	r15
	xor	r15, r11
	mov	r12, r14
	sar	r12, 63
	shr	r12
	xor	r12, r14
	xor	edi, edi
	xor	ebx, ebx
	cmp	r15, r12
	setge	dil
	setl	bl
	cmovge	r11, r14
	mov	r14, qword ptr [r13]
	mov	r15, qword ptr [rdx]
	mov	r12, r14
	sar	r12, 63
	shr	r12
	xor	r12, r14
	mov	r10, r9
	mov	r9, r8
	mov	r8, rdx
	mov	rdx, r13
	mov	r13, r15
	sar	r13, 63
	shr	r13
	xor	r13, r15
	xor	esi, esi
	xor	ecx, ecx
	cmp	r12, r13
	mov	r13, rdx
	mov	rdx, r8
	mov	r8, r9
	mov	r9, r10
	mov	r12, qword ptr [rbp - 24]
	mov	r10, qword ptr [rbp - 32]
	mov	qword ptr [r12 + 8*r10], r11
	lea	rax, [rax + 8*rbx]
	lea	r8, [r8 + 8*rdi]
	cmovl	r14, r15
	mov	qword ptr [r12 + 8*r9], r14
	setl	sil
	setge	cl
	shl	ecx, 3
	sub	r13, rcx
	shl	esi, 3
	sub	rdx, rsi
	inc	r10
	dec	r9
	cmp	qword ptr [rbp - 8], r10
	jne	.LBB1_23
	add	rdx, 8
	test	byte ptr [rbp - 16], 1
	je	.LBB1_26
	xor	ecx, ecx
	xor	r9d, r9d
	cmp	r8, rdx
	setae	cl
	setb	r9b
	mov	r11, rax
	cmovb	r11, r8
	mov	r11, qword ptr [r11]
	mov	qword ptr [r12 + 8*r10], r11
	lea	r8, [r8 + 8*r9]
	lea	rax, [rax + 8*rcx]
.LBB1_26:
	cmp	r8, rdx
	jne	.LBB1_28
	add	r13, 8
	cmp	rax, r13
	jne	.LBB1_28
.LBB1_31:
	.seh_startepilogue
	add	rsp, 104
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.LBB1_28:
.Ltmp0:
	call	_ZN4core5slice4sort6shared9smallsort22panic_on_ord_violation17h0f496a2e0d3034b7E
.Ltmp1:
.LBB1_29:
	ud2
	.seh_handlerdata
	.long	$cppxdata$_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E@IMGREL
	.section	.text,"xr",one_only,_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E,unique,1
	.seh_endproc
	.def	"?dtor$30@?0?_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$30@?0?_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E@4HA":
.seh_proc "?dtor$30@?0?_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E@4HA"
.LBB1_30:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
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
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 96]
	.seh_endprologue
	mov	r8, qword ptr [rbp - 16]
	shl	r8, 3
	mov	rcx, qword ptr [rbp - 24]
	mov	rdx, qword ptr [rbp - 40]
	call	memcpy
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.Lfunc_end0:
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E,unique,1
	.seh_endproc
	.section	.xdata,"dr",associative,_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E,unique,0
	.p2align	2, 0x0
$cppxdata$_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E:
	.long	429065506
	.long	1
	.long	$stateUnwindMap$_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E@IMGREL
	.long	0
	.long	0
	.long	3
	.long	$ip2state$_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E@IMGREL
	.long	96
	.long	0
	.long	1
$stateUnwindMap$_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E:
	.long	-1
	.long	"?dtor$30@?0?_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E@4HA"@IMGREL
$ip2state$_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E:
	.long	.Lfunc_begin0@IMGREL
	.long	-1
	.long	.Ltmp0@IMGREL+1
	.long	0
	.long	.Ltmp1@IMGREL+1
	.long	-1
	.section	.text,"xr",one_only,_ZN4core5slice4sort6shared9smallsort31small_sort_general_with_scratch17h121128fbaa943c76E,unique,1

