	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.09"
	.def	_ZN5alloc11collections11binary_heap23BinaryHeap$LT$T$C$A$GT$3pop17h56268c4507be7497E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections11binary_heap23BinaryHeap$LT$T$C$A$GT$3pop17h56268c4507be7497E,unique,0
	.globl	_ZN5alloc11collections11binary_heap23BinaryHeap$LT$T$C$A$GT$3pop17h56268c4507be7497E
	.p2align	4
_ZN5alloc11collections11binary_heap23BinaryHeap$LT$T$C$A$GT$3pop17h56268c4507be7497E:
.seh_proc _ZN5alloc11collections11binary_heap23BinaryHeap$LT$T$C$A$GT$3pop17h56268c4507be7497E
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	.seh_endprologue
	mov	r10, qword ptr [rcx + 16]
	test	r10, r10
	je	.LBB0_7
	mov	rdi, r10
	mov	eax, 1
	dec	rdi
	mov	qword ptr [rcx + 16], rdi
	mov	r8, qword ptr [rcx + 8]
	mov	ecx, dword ptr [r8 + 4*r10 - 4]
	je	.LBB0_8
	mov	edx, dword ptr [r8]
	mov	dword ptr [r8], ecx
	xor	esi, esi
	mov	r9, rdi
	sub	r9, 2
	cmovae	rsi, r9
	mov	r11d, 1
	xor	r9d, r9d
	cmp	r10, 4
	jae	.LBB0_4
	cmp	rdi, 2
	je	.LBB0_6
	jmp	.LBB0_15
	.p2align	4
.LBB0_4:
	mov	rdi, r9
	mov	ebx, dword ptr [r8 + 4*r11]
	xor	r9d, r9d
	cmp	ebx, dword ptr [r8 + 4*r11 + 4]
	setle	r9b
	add	r9, r11
	mov	r11d, dword ptr [r8 + 4*r9]
	mov	dword ptr [r8 + 4*rdi], r11d
	lea	rdi, [r9 + r9]
	lea	r11, [2*r9 + 1]
	cmp	rdi, rsi
	jb	.LBB0_4
	add	r10, -3
	cmp	rdi, r10
	jne	.LBB0_10
.LBB0_6:
	mov	r10d, dword ptr [r8 + 4*r11]
	mov	dword ptr [r8 + 4*r9], r10d
	mov	dword ptr [r8 + 4*r11], ecx
	mov	r9, r11
	jmp	.LBB0_11
.LBB0_7:
	xor	eax, eax
	.seh_startepilogue
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
.LBB0_8:
	mov	edx, ecx
	.seh_startepilogue
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
.LBB0_10:
	mov	dword ptr [r8 + 4*r9], ecx
.LBB0_11:
	mov	r10, r9
	.p2align	4
.LBB0_12:
	lea	r11, [r10 - 1]
	mov	r9, r11
	shr	r9
	mov	esi, dword ptr [r8 + 4*r9]
	cmp	ecx, esi
	jle	.LBB0_14
	mov	dword ptr [r8 + 4*r10], esi
	mov	r10, r9
	cmp	r11, 2
	jae	.LBB0_12
	jmp	.LBB0_15
.LBB0_14:
	mov	r9, r10
.LBB0_15:
	mov	dword ptr [r8 + 4*r9], ecx
	.seh_startepilogue
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
	.seh_endproc

	.def	_ZN5alloc11collections11binary_heap23BinaryHeap$LT$T$C$A$GT$4push17he7895344314ac40eE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections11binary_heap23BinaryHeap$LT$T$C$A$GT$4push17he7895344314ac40eE,unique,1
	.globl	_ZN5alloc11collections11binary_heap23BinaryHeap$LT$T$C$A$GT$4push17he7895344314ac40eE
	.p2align	4
_ZN5alloc11collections11binary_heap23BinaryHeap$LT$T$C$A$GT$4push17he7895344314ac40eE:
.seh_proc _ZN5alloc11collections11binary_heap23BinaryHeap$LT$T$C$A$GT$4push17he7895344314ac40eE
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 32
	.seh_stackalloc 32
	.seh_endprologue
	mov	edi, edx
	mov	rsi, rcx
	mov	rbx, qword ptr [rcx + 16]
	cmp	rbx, qword ptr [rcx]
	jne	.LBB1_2
	mov	rcx, rsi
	call	_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h7f6508ba8fc2e31eE
.LBB1_2:
	mov	rax, qword ptr [rsi + 8]
	mov	dword ptr [rax + 4*rbx], edi
	lea	rax, [rbx + 1]
	mov	qword ptr [rsi + 16], rax
	mov	rax, qword ptr [rsi + 8]
	mov	ecx, dword ptr [rax + 4*rbx]
	test	rbx, rbx
	je	.LBB1_3
	.p2align	4
.LBB1_4:
	lea	r8, [rbx - 1]
	mov	rdx, r8
	shr	rdx
	mov	r9d, dword ptr [rax + 4*rdx]
	cmp	ecx, r9d
	jle	.LBB1_5
	mov	dword ptr [rax + 4*rbx], r9d
	mov	rbx, rdx
	cmp	r8, 1
	ja	.LBB1_4
	jmp	.LBB1_7
.LBB1_3:
	xor	edx, edx
	jmp	.LBB1_7
.LBB1_5:
	mov	rdx, rbx
.LBB1_7:
	mov	dword ptr [rax + 4*rdx], ecx
	.seh_startepilogue
	add	rsp, 32
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
	.seh_endproc

