	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.11"
	.def	_ZN4core3ptr25swap_nonoverlapping_bytes26swap_nonoverlapping_chunks17h3b08a12c2ab878f1E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ptr25swap_nonoverlapping_bytes26swap_nonoverlapping_chunks17h3b08a12c2ab878f1E,unique,0
	.globl	_ZN4core3ptr25swap_nonoverlapping_bytes26swap_nonoverlapping_chunks17h3b08a12c2ab878f1E
	.p2align	4
_ZN4core3ptr25swap_nonoverlapping_bytes26swap_nonoverlapping_chunks17h3b08a12c2ab878f1E:
.seh_proc _ZN4core3ptr25swap_nonoverlapping_bytes26swap_nonoverlapping_chunks17h3b08a12c2ab878f1E
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	.seh_endprologue
	cmp	r8, 8
	jb	.LBB0_1
	lea	rax, [rcx + 8*r8]
	lea	r9, [rdx + 8*r8]
	cmp	rcx, r9
	setb	r9b
	cmp	rdx, rax
	setb	al
	test	r9b, al
	je	.LBB0_4
.LBB0_1:
	xor	eax, eax
.LBB0_7:
	mov	r10, r8
	mov	r9, rax
	and	r10, 3
	je	.LBB0_10
	mov	r11, rax
	.p2align	4
.LBB0_9:
	lea	r9, [r11 + 1]
	mov	rsi, qword ptr [rcx + 8*r11]
	mov	rdi, qword ptr [rdx + 8*r11]
	mov	qword ptr [rcx + 8*r11], rdi
	mov	qword ptr [rdx + 8*r11], rsi
	mov	r11, r9
	dec	r10
	jne	.LBB0_9
.LBB0_10:
	sub	rax, r8
	cmp	rax, -4
	ja	.LBB0_12
	.p2align	4
.LBB0_11:
	mov	rax, qword ptr [rcx + 8*r9]
	mov	r10, qword ptr [rdx + 8*r9]
	mov	qword ptr [rcx + 8*r9], r10
	mov	qword ptr [rdx + 8*r9], rax
	mov	rax, qword ptr [rcx + 8*r9 + 8]
	mov	r10, qword ptr [rdx + 8*r9 + 8]
	mov	qword ptr [rcx + 8*r9 + 8], r10
	mov	qword ptr [rdx + 8*r9 + 8], rax
	mov	rax, qword ptr [rcx + 8*r9 + 16]
	mov	r10, qword ptr [rdx + 8*r9 + 16]
	mov	qword ptr [rcx + 8*r9 + 16], r10
	mov	qword ptr [rdx + 8*r9 + 16], rax
	mov	rax, qword ptr [rcx + 8*r9 + 24]
	mov	r10, qword ptr [rdx + 8*r9 + 24]
	mov	qword ptr [rcx + 8*r9 + 24], r10
	mov	qword ptr [rdx + 8*r9 + 24], rax
	add	r9, 4
	cmp	r8, r9
	jne	.LBB0_11
	jmp	.LBB0_12
.LBB0_4:
	mov	rax, r8
	and	rax, -8
	xor	r9d, r9d
	.p2align	4
.LBB0_5:
	vmovups	ymm0, ymmword ptr [rcx + 8*r9]
	vmovups	ymm1, ymmword ptr [rcx + 8*r9 + 32]
	vmovups	ymm2, ymmword ptr [rdx + 8*r9]
	vmovups	ymm3, ymmword ptr [rdx + 8*r9 + 32]
	vmovups	ymmword ptr [rcx + 8*r9], ymm2
	vmovups	ymmword ptr [rcx + 8*r9 + 32], ymm3
	vmovups	ymmword ptr [rdx + 8*r9], ymm0
	vmovups	ymmword ptr [rdx + 8*r9 + 32], ymm1
	add	r9, 8
	cmp	rax, r9
	jne	.LBB0_5
	cmp	r8, rax
	jne	.LBB0_7
.LBB0_12:
	.seh_startepilogue
	pop	rdi
	pop	rsi
	.seh_endepilogue
	vzeroupper
	ret
	.seh_endproc

	.def	_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E,unique,1
	.globl	_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E
	.p2align	4
_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E:
.Lfunc_begin0:
.seh_proc _ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E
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
	mov	eax, 4184
	call	__chkstk
	sub	rsp, rax
	.seh_stackalloc 4184
	lea	rbp, [rsp + 128]
	.seh_setframe rbp, 128
	.seh_endprologue
	mov	qword ptr [rbp + 4048], -2
	mov	r9, rdx
	shr	r9
	mov	rax, rdx
	sub	rax, r9
	cmp	rdx, 1000000
	mov	r13d, 1000000
	cmovb	r13, rdx
	cmp	r13, rax
	cmovbe	r13, rax
	cmp	r13, 513
	mov	qword ptr [rbp + 4032], r13
	jae	.LBB1_5
	lea	rsi, [rbp - 72]
	mov	r9d, 512
	xor	edi, edi
	jmp	.LBB1_2
.LBB1_5:
	lea	rdi, [8*r13]
	shr	rax, 61
	setne	al
	movabs	r9, 9223372036854775800
	cmp	rdi, r9
	seta	r9b
	or	r9b, al
	je	.LBB1_9
	xor	ebx, ebx
.LBB1_7:
	mov	byte ptr [rbp + 4047], 0
.Ltmp0:
	mov	rcx, rbx
	mov	rdx, rdi
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
.Ltmp1:
	ud2
.LBB1_9:
	mov	r14, r8
	mov	r15, rcx
	mov	r12, rdx
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	ebx, 8
	mov	edx, 8
	mov	rcx, rdi
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB1_7
	mov	rsi, rax
	mov	dil, 1
	mov	r9, r13
	mov	rdx, r12
	mov	rcx, r15
	mov	r8, r14
.LBB1_2:
	mov	qword ptr [rbp + 4024], rsi
	mov	byte ptr [rbp + 4047], dil
.Ltmp2:
	cmp	rdx, 65
	mov	qword ptr [rsp + 40], r8
	setb	byte ptr [rsp + 32]
	mov	r8, rsi
	call	_ZN4core5slice4sort6stable5drift4sort17h04c57f3340e3dabaE
.Ltmp3:
	mov	rdx, qword ptr [rbp + 4032]
	test	rdx, rdx
	setne	al
	test	al, dil
	je	.LBB1_4
	shl	rdx, 3
	mov	r8d, 8
	mov	rcx, rsi
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB1_4:
	nop
	.seh_startepilogue
	add	rsp, 4184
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
	.seh_handlerdata
	.long	$cppxdata$_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E@IMGREL
	.section	.text,"xr",one_only,_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E,unique,1
	.seh_endproc
	.def	"?dtor$11@?0?_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$11@?0?_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E@4HA":
.seh_proc "?dtor$11@?0?_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E@4HA"
.LBB1_11:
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
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rdx, qword ptr [rbp + 4032]
	test	rdx, rdx
	je	.LBB1_14
	test	byte ptr [rbp + 4047], 1
	je	.LBB1_14
	mov	rcx, qword ptr [rbp + 4024]
	shl	rdx, 3
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB1_14:
	nop
	.seh_startepilogue
	add	rsp, 56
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
	.section	.text,"xr",one_only,_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E,unique,1
	.seh_endproc
	.section	.xdata,"dr",associative,_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E,unique,0
	.p2align	2, 0x0
$cppxdata$_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E:
	.long	429065506
	.long	1
	.long	$stateUnwindMap$_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E@IMGREL
	.long	0
	.long	0
	.long	3
	.long	$ip2state$_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E@IMGREL
	.long	4176
	.long	0
	.long	1
$stateUnwindMap$_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E:
	.long	-1
	.long	"?dtor$11@?0?_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E@4HA"@IMGREL
$ip2state$_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E:
	.long	.Lfunc_begin0@IMGREL
	.long	-1
	.long	.Ltmp0@IMGREL+1
	.long	0
	.long	.Ltmp3@IMGREL+1
	.long	-1
	.section	.text,"xr",one_only,_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E,unique,1

	.def	_ZN5alloc11collections5btree3map5entry28VacantEntry$LT$K$C$V$C$A$GT$12insert_entry17hc2365fc7f31c0c25E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree3map5entry28VacantEntry$LT$K$C$V$C$A$GT$12insert_entry17hc2365fc7f31c0c25E,unique,2
	.globl	_ZN5alloc11collections5btree3map5entry28VacantEntry$LT$K$C$V$C$A$GT$12insert_entry17hc2365fc7f31c0c25E
	.p2align	4
_ZN5alloc11collections5btree3map5entry28VacantEntry$LT$K$C$V$C$A$GT$12insert_entry17hc2365fc7f31c0c25E:
.seh_proc _ZN5alloc11collections5btree3map5entry28VacantEntry$LT$K$C$V$C$A$GT$12insert_entry17hc2365fc7f31c0c25E
	push	r14
	.seh_pushreg r14
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 104
	.seh_stackalloc 104
	.seh_endprologue
	mov	rbx, r8
	mov	rdi, rdx
	mov	rsi, rcx
	cmp	qword ptr [rdx + 8], 0
	je	.LBB2_2
	lea	rax, [rdi + 8]
	mov	rcx, qword ptr [rax + 16]
	mov	qword ptr [rsp + 64], rcx
	vmovups	xmm0, xmmword ptr [rax]
	vmovaps	xmmword ptr [rsp + 48], xmm0
	mov	r8d, dword ptr [rdi + 32]
	lea	rax, [rdi + 36]
	mov	qword ptr [rsp + 40], rax
	mov	qword ptr [rsp + 32], rdi
	lea	rcx, [rsp + 80]
	lea	rdx, [rsp + 48]
	mov	r9, rbx
	call	_ZN5alloc11collections5btree4node210Handle$LT$alloc..collections..btree..node..NodeRef$LT$alloc..collections..btree..node..marker..Mut$C$K$C$V$C$alloc..collections..btree..node..marker..Leaf$GT$$C$alloc..collections..btree..node..marker..Edge$GT$16insert_recursing17hb189720cff008ca5E
	mov	r14, qword ptr [rdi]
	mov	rax, qword ptr [rsp + 80]
	vmovups	xmm0, xmmword ptr [rsp + 88]
	jmp	.LBB2_4
.LBB2_2:
	mov	r14, qword ptr [rdi]
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	ecx, 144
	mov	edx, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB2_5
	mov	qword ptr [rax], 0
	mov	qword ptr [r14], rax
	mov	qword ptr [r14 + 8], 0
	mov	ecx, dword ptr [rdi + 32]
	mov	word ptr [rax + 142], 1
	mov	dword ptr [rax + 96], ecx
	mov	qword ptr [rax + 8], rbx
	vxorps	xmm0, xmm0, xmm0
.LBB2_4:
	inc	qword ptr [r14 + 16]
	mov	rcx, qword ptr [rdi]
	mov	qword ptr [rsi], rax
	vmovups	xmmword ptr [rsi + 8], xmm0
	mov	qword ptr [rsi + 24], rcx
	mov	rax, rsi
	.seh_startepilogue
	add	rsp, 104
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r14
	.seh_endepilogue
	ret
.LBB2_5:
	mov	ecx, 8
	mov	edx, 144
	call	_ZN5alloc5alloc18handle_alloc_error17hb33693e6d983f358E
	int3
	.seh_endproc

	.def	_ZN5alloc11collections5btree3map5entry30OccupiedEntry$LT$K$C$V$C$A$GT$6insert17h466cbf6e39e37284E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree3map5entry30OccupiedEntry$LT$K$C$V$C$A$GT$6insert17h466cbf6e39e37284E,unique,3
	.globl	_ZN5alloc11collections5btree3map5entry30OccupiedEntry$LT$K$C$V$C$A$GT$6insert17h466cbf6e39e37284E
	.p2align	4
_ZN5alloc11collections5btree3map5entry30OccupiedEntry$LT$K$C$V$C$A$GT$6insert17h466cbf6e39e37284E:
	mov	r8, qword ptr [rcx]
	mov	rcx, qword ptr [rcx + 16]
	mov	rax, qword ptr [r8 + 8*rcx + 8]
	mov	qword ptr [r8 + 8*rcx + 8], rdx
	ret

	.def	_ZN5alloc11collections5btree3map5entry30OccupiedEntry$LT$K$C$V$C$A$GT$8into_mut17hd7433928ed31bda3E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree3map5entry30OccupiedEntry$LT$K$C$V$C$A$GT$8into_mut17hd7433928ed31bda3E,unique,4
	.globl	_ZN5alloc11collections5btree3map5entry30OccupiedEntry$LT$K$C$V$C$A$GT$8into_mut17hd7433928ed31bda3E
	.p2align	4
_ZN5alloc11collections5btree3map5entry30OccupiedEntry$LT$K$C$V$C$A$GT$8into_mut17hd7433928ed31bda3E:
	mov	rax, qword ptr [rcx]
	mov	rcx, qword ptr [rcx + 16]
	lea	rax, [rax + 8*rcx]
	add	rax, 8
	ret

	.def	_ZN5alloc11collections5btree8navigate39LazyLeafRange$LT$BorrowType$C$K$C$V$GT$10init_front17ha0eff7f978cfadd6E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree8navigate39LazyLeafRange$LT$BorrowType$C$K$C$V$GT$10init_front17ha0eff7f978cfadd6E,unique,5
	.globl	_ZN5alloc11collections5btree8navigate39LazyLeafRange$LT$BorrowType$C$K$C$V$GT$10init_front17ha0eff7f978cfadd6E
	.p2align	4
_ZN5alloc11collections5btree8navigate39LazyLeafRange$LT$BorrowType$C$K$C$V$GT$10init_front17ha0eff7f978cfadd6E:
	mov	rdx, qword ptr [rcx]
	cmp	rdx, 1
	jne	.LBB5_10
	cmp	qword ptr [rcx + 8], 0
	jne	.LBB5_10
	lea	rax, [rcx + 16]
	mov	r8, qword ptr [rcx + 16]
	mov	r9, qword ptr [rcx + 24]
	test	r9, r9
	je	.LBB5_9
	mov	r10, r9
	and	r10, 7
	je	.LBB5_4
	xor	r11d, r11d
	.p2align	4
.LBB5_6:
	mov	r8, qword ptr [r8 + 144]
	inc	r11
	cmp	r10, r11
	jne	.LBB5_6
	mov	r10, r9
	sub	r10, r11
	cmp	r9, 8
	jb	.LBB5_9
	.p2align	4
.LBB5_11:
	mov	r8, qword ptr [r8 + 144]
	mov	r8, qword ptr [r8 + 144]
	mov	r8, qword ptr [r8 + 144]
	mov	r8, qword ptr [r8 + 144]
	mov	r8, qword ptr [r8 + 144]
	mov	r8, qword ptr [r8 + 144]
	mov	r8, qword ptr [r8 + 144]
	mov	r8, qword ptr [r8 + 144]
	add	r10, -8
	jne	.LBB5_11
.LBB5_9:
	mov	qword ptr [rcx], 1
	mov	qword ptr [rcx + 8], r8
	vxorps	xmm0, xmm0, xmm0
	vmovups	xmmword ptr [rax], xmm0
.LBB5_10:
	add	rcx, 8
	xor	eax, eax
	test	dl, dl
	cmovne	rax, rcx
	ret
.LBB5_4:
	mov	r10, r9
	cmp	r9, 8
	jae	.LBB5_11
	jmp	.LBB5_9

	.def	_ZN5alloc11collections5btree8navigate75LazyLeafRange$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$GT$10take_front17h165e73d44fb21036E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections5btree8navigate75LazyLeafRange$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$GT$10take_front17h165e73d44fb21036E,unique,6
	.globl	_ZN5alloc11collections5btree8navigate75LazyLeafRange$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$GT$10take_front17h165e73d44fb21036E
	.p2align	4
_ZN5alloc11collections5btree8navigate75LazyLeafRange$LT$alloc..collections..btree..node..marker..Dying$C$K$C$V$GT$10take_front17h165e73d44fb21036E:
	mov	rax, rcx
	mov	r9, qword ptr [rdx + 8]
	mov	rcx, qword ptr [rdx + 16]
	mov	r8, qword ptr [rdx + 24]
	test	byte ptr [rdx], 1
	mov	qword ptr [rdx], 0
	je	.LBB6_3
	test	r9, r9
	je	.LBB6_5
	mov	qword ptr [rax], r9
	mov	qword ptr [rax + 8], rcx
	mov	qword ptr [rax + 16], r8
	ret
.LBB6_3:
	mov	qword ptr [rax], 0
	ret
.LBB6_5:
	test	r8, r8
	je	.LBB6_13
	mov	rdx, r8
	and	rdx, 7
	je	.LBB6_7
	xor	r9d, r9d
	.p2align	4
.LBB6_9:
	mov	rcx, qword ptr [rcx + 144]
	inc	r9
	cmp	rdx, r9
	jne	.LBB6_9
	mov	rdx, r8
	sub	rdx, r9
	cmp	r8, 8
	jb	.LBB6_13
	.p2align	4
.LBB6_12:
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	mov	rcx, qword ptr [rcx + 144]
	add	rdx, -8
	jne	.LBB6_12
.LBB6_13:
	mov	qword ptr [rax], rcx
	vxorps	xmm0, xmm0, xmm0
	vmovups	xmmword ptr [rax + 8], xmm0
	ret
.LBB6_7:
	mov	rdx, r8
	cmp	r8, 8
	jae	.LBB6_12
	jmp	.LBB6_13

