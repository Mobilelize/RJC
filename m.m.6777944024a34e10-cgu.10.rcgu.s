	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.10"
	.def	_ZN4core5slice4sort6shared5pivot11median3_rec17h381d72a1d710f631E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core5slice4sort6shared5pivot11median3_rec17h381d72a1d710f631E,unique,0
	.globl	_ZN4core5slice4sort6shared5pivot11median3_rec17h381d72a1d710f631E
	.p2align	4
_ZN4core5slice4sort6shared5pivot11median3_rec17h381d72a1d710f631E:
.seh_proc _ZN4core5slice4sort6shared5pivot11median3_rec17h381d72a1d710f631E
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
	sub	rsp, 48
	.seh_stackalloc 48
	.seh_endprologue
	mov	rbx, r8
	mov	rsi, rdx
	mov	rdi, rcx
	movabs	rax, 2305843009213693944
	test	r9, rax
	je	.LBB0_2
	mov	r13, qword ptr [rsp + 144]
	shr	r9, 3
	mov	r14, r9
	shl	r14, 5
	lea	rdx, [rdi + r14]
	imul	r15, r9, 56
	lea	r8, [rdi + r15]
	mov	qword ptr [rsp + 32], r13
	mov	rcx, rdi
	mov	r12, r9
	call	_ZN4core5slice4sort6shared5pivot11median3_rec17h381d72a1d710f631E
	mov	rdi, rax
	lea	rdx, [rsi + r14]
	lea	r8, [rsi + r15]
	mov	qword ptr [rsp + 32], r13
	mov	rcx, rsi
	mov	r9, r12
	call	_ZN4core5slice4sort6shared5pivot11median3_rec17h381d72a1d710f631E
	mov	rsi, rax
	add	r14, rbx
	add	r15, rbx
	mov	qword ptr [rsp + 32], r13
	mov	rcx, rbx
	mov	rdx, r14
	mov	r8, r15
	mov	r9, r12
	call	_ZN4core5slice4sort6shared5pivot11median3_rec17h381d72a1d710f631E
	mov	rbx, rax
.LBB0_2:
	mov	rax, qword ptr [rdi]
	mov	rcx, qword ptr [rsi]
	mov	rdx, rax
	sar	rdx, 63
	shr	rdx
	xor	rdx, rax
	mov	rax, rcx
	sar	rax, 63
	shr	rax
	xor	rax, rcx
	cmp	rdx, rax
	setl	cl
	mov	r8, qword ptr [rbx]
	mov	r9, r8
	sar	r9, 63
	shr	r9
	xor	r9, r8
	cmp	rdx, r9
	setl	dl
	xor	dl, cl
	cmp	rax, r9
	setl	al
	xor	al, cl
	cmovne	rsi, rbx
	test	dl, dl
	cmovne	rsi, rdi
	mov	rax, rsi
	.seh_startepilogue
	add	rsp, 48
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	.seh_endepilogue
	ret
	.seh_endproc

	.def	_ZN4core5slice4sort6stable5merge5merge17hb5c9770bcb1d76cdE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core5slice4sort6stable5merge5merge17hb5c9770bcb1d76cdE,unique,1
	.globl	_ZN4core5slice4sort6stable5merge5merge17hb5c9770bcb1d76cdE
	.p2align	4
_ZN4core5slice4sort6stable5merge5merge17hb5c9770bcb1d76cdE:
.seh_proc _ZN4core5slice4sort6stable5merge5merge17hb5c9770bcb1d76cdE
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
	sub	rsp, 32
	.seh_stackalloc 32
	.seh_endprologue
	mov	rdi, qword ptr [rsp + 128]
	test	rdi, rdi
	sete	al
	mov	rbx, rdx
	sub	rbx, rdi
	setbe	r10b
	or	r10b, al
	jne	.LBB1_11
	cmp	rbx, rdi
	mov	r14, rdi
	cmovb	r14, rbx
	cmp	r9, r14
	jae	.LBB1_2
.LBB1_11:
	.seh_startepilogue
	add	rsp, 32
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	.seh_endepilogue
	ret
.LBB1_2:
	mov	r15, rdx
	lea	rsi, [rcx + 8*rdi]
	cmp	rdi, rbx
	mov	r12, rcx
	mov	rdx, rcx
	cmova	rdx, rsi
	lea	rax, [8*r14]
	mov	rcx, r8
	mov	r13, r8
	mov	r8, rax
	call	memcpy
	mov	rdx, r13
	lea	r8, [8*r14]
	add	r8, r13
	cmp	rdi, rbx
	jbe	.LBB1_3
	mov	rax, r12
	lea	rcx, [r12 + 8*r15]
	add	rcx, -8
	.p2align	4
.LBB1_7:
	mov	r9, qword ptr [r8 - 8]
	mov	r10, qword ptr [rsi - 8]
	mov	r11, r9
	sar	r11, 63
	shr	r11
	xor	r11, r9
	mov	rdi, r10
	sar	rdi, 63
	shr	rdi
	xor	rdi, r10
	xor	ebx, ebx
	xor	r14d, r14d
	cmp	r11, rdi
	setl	bl
	setge	r14b
	cmovl	r9, r10
	mov	qword ptr [rcx], r9
	lea	rsi, [rsi + 8*r14]
	add	rsi, -8
	lea	r8, [r8 + 8*rbx]
	add	r8, -8
	cmp	rsi, rax
	je	.LBB1_9
	add	rcx, -8
	cmp	r8, rdx
	jne	.LBB1_7
.LBB1_9:
	mov	rcx, rsi
	jmp	.LBB1_10
.LBB1_3:
	mov	rcx, r12
	lea	rax, [r12 + 8*r15]
	.p2align	4
.LBB1_4:
	mov	r11, qword ptr [rsi]
	mov	rdi, qword ptr [rdx]
	mov	r10, r11
	sar	r10, 63
	shr	r10
	xor	r10, r11
	mov	rbx, rdi
	sar	rbx, 63
	shr	rbx
	xor	rbx, rdi
	xor	r9d, r9d
	xor	r14d, r14d
	cmp	r10, rbx
	setl	r10b
	setge	r14b
	cmovl	rdi, r11
	mov	qword ptr [rcx], rdi
	lea	rdx, [rdx + 8*r14]
	add	rcx, 8
	cmp	rdx, r8
	je	.LBB1_10
	mov	r9b, r10b
	lea	rsi, [rsi + 8*r9]
	cmp	rsi, rax
	jne	.LBB1_4
.LBB1_10:
	sub	r8, rdx
	.seh_startepilogue
	add	rsp, 32
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	.seh_endepilogue
	jmp	memcpy
	.seh_endproc

	.def	_ZN4core5slice5index5range17h389c162b6466a402E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core5slice5index5range17h389c162b6466a402E,unique,2
	.globl	_ZN4core5slice5index5range17h389c162b6466a402E
	.p2align	4
_ZN4core5slice5index5range17h389c162b6466a402E:
	xor	eax, eax
	mov	rdx, rcx
	ret

